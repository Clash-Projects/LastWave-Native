// Private native android::AudioTrack output requesting AUDIO_OUTPUT_FLAG_DIRECT (0x1).
//
// No public Java or NDK API exposes a bare AUDIO_OUTPUT_FLAG_DIRECT flag for linear PCM:
// Android's AudioPolicyManager skips `direct_pcm_out` for <= 192 kHz / <= 2 ch PCM
// unless DIRECT is explicitly set. Here we resolve the already-mapped system C++
// symbols in libaudioclient.so, framework-permission-aidl-cpp.so, and libutils.so
// directly from our own process's ELF tables (via /proc/self/maps), instantiate an
// android::AudioTrack with AUDIO_OUTPUT_FLAG_DIRECT, verify track->isDirect(), and
// fail closed so LastWave falls back cleanly to DirectTrackStream / AAudio MMAP / mixer.
//
// Supported ABI: arm64-v8a, Android 10+ (API 29+):
//  - API 34+ (Android 14+): AttributionSourceState (deviceId at +0x10, sizeof == 0x98).
//  - API 29-33 (Android 10-13, e.g. LG Hi-Res DACs) & fallback: AudioTrack() + legacy
//    set(..., uid, pid, ...), which constructs AttributionSourceState inside libaudioclient.

#include <android/api-level.h>
#include <android/log.h>
#include <jni.h>

#if defined(__aarch64__)

#include <elf.h>
#include <unistd.h>

#include <algorithm>
#include <cerrno>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <optional>
#include <string>
#include <vector>

#define LOG_TAG "LwQualcommDirect"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace {

// Match InternalDirectStream.ENC_* constants.
constexpr int kEncI16 = 0;
constexpr int kEncI24 = 1;
constexpr int kEncI32 = 2;
constexpr int kEncFloat = 3;

struct MappedElf {
    uintptr_t loadBias = 0;
    const Elf64_Sym *symtab = nullptr;
    const char *strtab = nullptr;
    const uint32_t *gnuHash = nullptr;
    const uint32_t *sysvHash = nullptr;
};

bool suffixMatch(const char *path, const char *suffix) {
    const size_t plen = std::strlen(path);
    const size_t slen = std::strlen(suffix);
    return plen >= slen && std::memcmp(path + plen - slen, suffix, slen) == 0;
}

bool findMappedElf(const char *soSuffix, MappedElf &out) {
    FILE *f = std::fopen("/proc/self/maps", "r");
    if (!f) return false;

    uintptr_t mapBase = 0;
    char line[1024];
    while (std::fgets(line, static_cast<int>(sizeof(line)), f)) {
        unsigned long start = 0;
        unsigned long end = 0;
        unsigned long offset = 0;
        char perms[8] = {};
        int pathPos = 0;
        if (std::sscanf(line, "%lx-%lx %7s %lx %*x:%*x %*lu %n",
                        &start, &end, perms, &offset, &pathPos) < 4) {
            continue;
        }
        if (offset != 0 || perms[0] != 'r' || pathPos <= 0) continue;
        char *path = line + pathPos;
        size_t len = std::strlen(path);
        while (len > 0 && (path[len - 1] == '\n' || path[len - 1] == '\r')) {
            path[--len] = '\0';
        }
        if (suffixMatch(path, soSuffix)) {
            mapBase = static_cast<uintptr_t>(start);
            break;
        }
    }
    std::fclose(f);
    if (!mapBase) return false;

    const auto *ehdr = reinterpret_cast<const Elf64_Ehdr *>(mapBase);
    if (std::memcmp(ehdr->e_ident, ELFMAG, SELFMAG) != 0 ||
        ehdr->e_ident[EI_CLASS] != ELFCLASS64 ||
        ehdr->e_machine != EM_AARCH64) {
        return false;
    }

    const auto *phdrs = reinterpret_cast<const Elf64_Phdr *>(mapBase + ehdr->e_phoff);
    bool haveLoad = false;
    uintptr_t firstLoadVaddr = 0;
    const Elf64_Phdr *dynPhdr = nullptr;
    for (uint16_t i = 0; i < ehdr->e_phnum; ++i) {
        if (phdrs[i].p_type == PT_LOAD && !haveLoad) {
            firstLoadVaddr = phdrs[i].p_vaddr;
            haveLoad = true;
        } else if (phdrs[i].p_type == PT_DYNAMIC) {
            dynPhdr = &phdrs[i];
        }
    }
    if (!haveLoad || !dynPhdr) return false;

    const uintptr_t bias = mapBase - firstLoadVaddr;
    const auto *dyn = reinterpret_cast<const Elf64_Dyn *>(bias + dynPhdr->p_vaddr);
    auto toAddr = [bias](uintptr_t p) -> uintptr_t { return (p >= bias) ? p : (bias + p); };

    out = {};
    out.loadBias = bias;
    for (; dyn->d_tag != DT_NULL; ++dyn) {
        switch (dyn->d_tag) {
            case DT_SYMTAB:
                out.symtab = reinterpret_cast<const Elf64_Sym *>(toAddr(dyn->d_un.d_ptr));
                break;
            case DT_STRTAB:
                out.strtab = reinterpret_cast<const char *>(toAddr(dyn->d_un.d_ptr));
                break;
            case DT_GNU_HASH:
                out.gnuHash = reinterpret_cast<const uint32_t *>(toAddr(dyn->d_un.d_ptr));
                break;
            case DT_HASH:
                out.sysvHash = reinterpret_cast<const uint32_t *>(toAddr(dyn->d_un.d_ptr));
                break;
            default:
                break;
        }
    }
    return out.symtab != nullptr && out.strtab != nullptr &&
           (out.gnuHash != nullptr || out.sysvHash != nullptr);
}

uint32_t gnuHashStr(const char *s) {
    uint32_t h = 5381u;
    for (const auto *p = reinterpret_cast<const uint8_t *>(s); *p; ++p) {
        h = (h << 5u) + h + *p;
    }
    return h;
}

uint32_t sysvHashStr(const char *s) {
    uint32_t h = 0u;
    for (const auto *p = reinterpret_cast<const uint8_t *>(s); *p; ++p) {
        h = (h << 4u) + *p;
        const uint32_t g = h & 0xf0000000u;
        if (g) h ^= g >> 24u;
        h &= ~g;
    }
    return h;
}

void *elfLookup(const MappedElf &elf, const char *name) {
    if (elf.gnuHash) {
        const uint32_t nbuckets = elf.gnuHash[0];
        const uint32_t symoffset = elf.gnuHash[1];
        const uint32_t bloomSize = elf.gnuHash[2];
        const uint32_t bloomShift = elf.gnuHash[3];
        if (nbuckets == 0 || bloomSize == 0) return nullptr;
        const auto *bloom = reinterpret_cast<const uint64_t *>(elf.gnuHash + 4);
        const uint32_t *buckets = reinterpret_cast<const uint32_t *>(bloom + bloomSize);
        const uint32_t *chains = buckets + nbuckets;

        const uint32_t h = gnuHashStr(name);
        const uint64_t word = bloom[(h / 64u) % bloomSize];
        const uint64_t mask = (uint64_t{1} << (h % 64u)) | (uint64_t{1} << ((h >> bloomShift) % 64u));
        if ((word & mask) != mask) return nullptr;

        uint32_t idx = buckets[h % nbuckets];
        if (idx < symoffset) return nullptr;

        for (;; ++idx) {
            const uint32_t ch = chains[idx - symoffset];
            if ((ch | 1u) == (h | 1u)) {
                const Elf64_Sym &sym = elf.symtab[idx];
                if (sym.st_shndx != SHN_UNDEF && std::strcmp(elf.strtab + sym.st_name, name) == 0) {
                    return reinterpret_cast<void *>(elf.loadBias + sym.st_value);
                }
            }
            if (ch & 1u) break;
        }
        return nullptr;
    }

    if (elf.sysvHash) {
        const uint32_t nbuckets = elf.sysvHash[0];
        if (nbuckets == 0) return nullptr;
        const uint32_t *buckets = elf.sysvHash + 2;
        const uint32_t *chains = buckets + nbuckets;
        const uint32_t h = sysvHashStr(name);
        for (uint32_t idx = buckets[h % nbuckets]; idx != 0; idx = chains[idx]) {
            const Elf64_Sym &sym = elf.symtab[idx];
            if (sym.st_shndx != SHN_UNDEF && std::strcmp(elf.strtab + sym.st_name, name) == 0) {
                return reinterpret_cast<void *>(elf.loadBias + sym.st_value);
            }
        }
    }
    return nullptr;
}

constexpr int32_t kAudioStreamDefault = -1;
constexpr uint32_t kAudioFormatPcm24Packed = 0x6u;
constexpr uint32_t kAudioChannelOutMono = 0x1u;
constexpr uint32_t kAudioChannelOutStereo = 0x3u;
constexpr uint32_t kAudioOutputFlagDirect = 0x1u;
constexpr int32_t kTransferSync = 3;
constexpr uint32_t kAudioContentTypeMusic = 2u;
constexpr uint32_t kAudioUsageMedia = 1u;

struct AudioAttributes {
    uint32_t contentType;
    uint32_t usage;
    uint32_t source;
    uint32_t flags;
    char tags[256];
};
static_assert(sizeof(AudioAttributes) == 0x110);

struct EmptySp {
    void *ptr = nullptr;
};
struct EmptyWp {
    void *ptr = nullptr;
    void *refs = nullptr;
};
static_assert(sizeof(EmptySp) == 8);
static_assert(sizeof(EmptyWp) == 16);

struct AttributionSourceState {
    const void *vptr = nullptr;                                            // 0x00
    int32_t pid = -1;                                                      // 0x08
    int32_t uid = -1;                                                      // 0x0c
    int32_t deviceId = 0;                                                  // 0x10
    int32_t pad0 = 0;                                                      // 0x14
    std::optional<std::string> packageName;                                // 0x18 (0x20)
    std::optional<std::string> attributionTag;                             // 0x38 (0x20)
    void *token = nullptr;                                                 // 0x58 (0x08)
    std::optional<std::vector<std::optional<std::string>>> renouncedPerms; // 0x60 (0x20)
    std::vector<uint8_t> next;                                             // 0x80 (0x18)
};
static_assert(sizeof(AttributionSourceState) == 0x98);
static_assert(offsetof(AttributionSourceState, pid) == 0x08);
static_assert(offsetof(AttributionSourceState, uid) == 0x0c);
static_assert(offsetof(AttributionSourceState, deviceId) == 0x10);
static_assert(offsetof(AttributionSourceState, packageName) == 0x18);
static_assert(offsetof(AttributionSourceState, attributionTag) == 0x38);
static_assert(offsetof(AttributionSourceState, token) == 0x58);
static_assert(offsetof(AttributionSourceState, renouncedPerms) == 0x60);
static_assert(offsetof(AttributionSourceState, next) == 0x80);

struct PrivateApi {
    bool ready = false;
    bool useAttributionAbi = false;
    intptr_t refBaseOffset = 0;
    size_t trackSize = 0;
    const void *attrVptr = nullptr;

    void *(*opNew)(size_t) = nullptr;
    void (*ctorAttr)(void *self, const AttributionSourceState &attr) = nullptr;
    void (*ctorLegacy)(void *self) = nullptr;
    int32_t (*setAttr)(
        void *self,
        int32_t streamType,
        uint32_t sampleRate,
        uint32_t format,
        uint32_t channelMask,
        size_t frameCount,
        uint32_t flags,
        const EmptyWp &callback,
        int32_t notificationFrames,
        const EmptySp &sharedBuffer,
        bool threadCanCallJava,
        int32_t sessionId,
        int32_t transferType,
        const void *offloadInfo,
        const AttributionSourceState &attributionSource,
        const AudioAttributes *attributes,
        bool doNotReconnect,
        float maxRequiredSpeed,
        int32_t selectedDeviceId,
        const std::string &opPackageName) = nullptr;
    int32_t (*setLegacy)(
        void *self,
        int32_t streamType,
        uint32_t sampleRate,
        uint32_t format,
        uint32_t channelMask,
        size_t frameCount,
        uint32_t flags,
        void (*callback)(int, void *, void *),
        void *user,
        int32_t notificationFrames,
        const EmptySp &sharedBuffer,
        bool threadCanCallJava,
        int32_t sessionId,
        int32_t transferType,
        const void *offloadInfo,
        uint32_t uid,
        int32_t pid,
        const AudioAttributes *attributes,
        bool doNotReconnect,
        float maxRequiredSpeed,
        int32_t selectedDeviceId) = nullptr;

    int32_t (*start)(void *self) = nullptr;
    void (*pause)(void *self) = nullptr;
    void (*stop)(void *self) = nullptr;
    void (*flush)(void *self) = nullptr;
    ssize_t (*write)(void *self, const void *buffer, size_t size, bool blocking) = nullptr;
    int32_t (*setVolume)(void *self, float volume) = nullptr;
    int32_t (*getPosition)(void *self, uint32_t *position) = nullptr;
    size_t (*getBufferSizeInFrames)(void *self) = nullptr;
    bool (*isDirect)(const void *self) = nullptr;
    bool (*stopped)(const void *self) = nullptr;
    uint32_t (*getSampleRate)(const void *self) = nullptr;
    uint32_t (*getHalSampleRate)(const void *self) = nullptr;
    uint32_t (*getHalFormat)(const void *self) = nullptr;
    uint32_t (*getUnderrunCount)(const void *self) = nullptr;

    void (*incStrong)(const void *refBase, const void *id) = nullptr;
    void (*decStrong)(const void *refBase, const void *id) = nullptr;
};

template <typename Fn>
bool bindSym(const MappedElf &elf, const char *sym, Fn &dst) {
    void *p = elfLookup(elf, sym);
    if (!p) {
        LOGW("missing symbol: %s", sym);
        return false;
    }
    dst = reinterpret_cast<Fn>(p);
    return true;
}

const PrivateApi &getApi() {
    static PrivateApi api;
    static std::once_flag once;
    std::call_once(once, [] {
        MappedElf audioElf{};
        MappedElf utilsElf{};
        MappedElf cxxElf{};
        if (!findMappedElf("/libaudioclient.so", audioElf)) {
            LOGW("libaudioclient.so not mapped");
            return;
        }
        if (!findMappedElf("/libutils.so", utilsElf)) {
            LOGW("libutils.so not mapped");
            return;
        }
        if (findMappedElf("/libc++.so", cxxElf)) {
            api.opNew = reinterpret_cast<void *(*)(size_t)>(elfLookup(cxxElf, "_Znwm"));
        }
        if (!api.opNew) {
            api.opNew = &::operator new;
        }

        const auto *trackVtable = reinterpret_cast<const intptr_t *>(
            elfLookup(audioElf, "_ZTVN7android10AudioTrackE"));
        if (!trackVtable) {
            LOGW("missing AudioTrack vtable");
            return;
        }

        const intptr_t vbaseOffset = trackVtable[0];
        if (vbaseOffset < 0x100 || vbaseOffset > 0x2000 || (vbaseOffset & 7) != 0) {
            LOGW("unexpected AudioTrack RefBase vbase offset: 0x%lx", static_cast<long>(vbaseOffset));
            return;
        }
        api.refBaseOffset = vbaseOffset;
        api.trackSize = static_cast<size_t>(vbaseOffset) + 16u;

        // API 34+ AttributionSourceState ABI (has deviceId at +0x10, sizeof == 0x98).
        // Older APIs (29-33) use AudioTrack() + legacy set(..., uid, pid, ...), which
        // also lets libaudioclient construct its own AttributionSourceState on API 31-33.
        if (android_get_device_api_level() >= 34) {
            MappedElf permElf{};
            if (findMappedElf("/framework-permission-aidl-cpp.so", permElf)) {
                const auto *attrVtable = reinterpret_cast<const uint8_t *>(
                    elfLookup(permElf, "_ZTVN7android7content22AttributionSourceStateE"));
                if (attrVtable) {
                    api.attrVptr = attrVtable + 0x10;
                    api.useAttributionAbi =
                        bindSym(audioElf, "_ZN7android10AudioTrackC1ERKNS_7content22AttributionSourceStateE", api.ctorAttr) &&
                        bindSym(audioElf,
                                "_ZN7android10AudioTrack3setE19audio_stream_type_tj14audio_format_t20audio_channel_mask_t"
                                "m20audio_output_flags_tRKNS_2wpINS0_19IAudioTrackCallbackEEEiRKNS_2spINS_7IMemoryEEEb"
                                "15audio_session_tNS0_13transfer_typeEPK20audio_offload_info_t"
                                "RKNS_7content22AttributionSourceStateEPK18audio_attributes_tbfi"
                                "RKNSt3__112basic_stringIcNSR_11char_traitsIcEENSR_9allocatorIcEEEE",
                                api.setAttr);
                }
            }
        }
        if (!api.useAttributionAbi) {
            const bool legacyOk =
                bindSym(audioElf, "_ZN7android10AudioTrackC1Ev", api.ctorLegacy) &&
                bindSym(audioElf,
                        "_ZN7android10AudioTrack3setE19audio_stream_type_tj14audio_format_tjm"
                        "20audio_output_flags_tPFviPvS4_ES4_iRKNS_2spINS_7IMemoryEEEb"
                        "15audio_session_tNS0_13transfer_typeEPK20audio_offload_info_t"
                        "jiPK18audio_attributes_tbfi",
                        api.setLegacy);
            if (!legacyOk) return;
        }

        const bool ok =
            bindSym(audioElf, "_ZN7android10AudioTrack5startEv", api.start) &&
            bindSym(audioElf, "_ZN7android10AudioTrack5pauseEv", api.pause) &&
            bindSym(audioElf, "_ZN7android10AudioTrack4stopEv", api.stop) &&
            bindSym(audioElf, "_ZN7android10AudioTrack5flushEv", api.flush) &&
            bindSym(audioElf, "_ZN7android10AudioTrack5writeEPKvmb", api.write) &&
            bindSym(audioElf, "_ZN7android10AudioTrack9setVolumeEf", api.setVolume) &&
            bindSym(audioElf, "_ZN7android10AudioTrack11getPositionEPj", api.getPosition) &&
            bindSym(audioElf, "_ZN7android10AudioTrack21getBufferSizeInFramesEv", api.getBufferSizeInFrames) &&
            bindSym(audioElf, "_ZNK7android10AudioTrack8isDirectEv", api.isDirect) &&
            bindSym(audioElf, "_ZNK7android10AudioTrack7stoppedEv", api.stopped) &&
            bindSym(utilsElf, "_ZNK7android7RefBase9incStrongEPKv", api.incStrong) &&
            bindSym(utilsElf, "_ZNK7android7RefBase9decStrongEPKv", api.decStrong);

        // Optional rate/format/underrun getters (getHalSampleRate/getHalFormat added in Android 14).
        if (void *sr = elfLookup(audioElf, "_ZNK7android10AudioTrack13getSampleRateEv")) {
            api.getSampleRate = reinterpret_cast<uint32_t (*)(const void *)>(sr);
        }
        if (void *hr = elfLookup(audioElf, "_ZNK7android10AudioTrack16getHalSampleRateEv")) {
            api.getHalSampleRate = reinterpret_cast<uint32_t (*)(const void *)>(hr);
        }
        if (void *hf = elfLookup(audioElf, "_ZNK7android10AudioTrack12getHalFormatEv")) {
            api.getHalFormat = reinterpret_cast<uint32_t (*)(const void *)>(hf);
        }
        if (void *u = elfLookup(audioElf, "_ZNK7android10AudioTrack16getUnderrunCountEv")) {
            api.getUnderrunCount = reinterpret_cast<uint32_t (*)(const void *)>(u);
        }

        if (ok) {
            api.ready = true;
            LOGI("private AudioTrack ABI resolved (abi=%s, api=%d, trackSize=0x%zx, refBaseOff=0x%lx)",
                 api.useAttributionAbi ? "attr34" : "legacy",
                 android_get_device_api_level(),
                 api.trackSize,
                 static_cast<long>(api.refBaseOffset));
        }
    });
    return api;
}

struct QualcommDirect {
    void *track = nullptr;
    int channels = 2;
    size_t outFrameBytes = 6;
    uint32_t halRate = 0;
    uint32_t halFormat = 0;
    uint64_t bufferFrames = 0;
    uint32_t lastPos32 = 0;
    uint64_t posHigh = 0;
    uint64_t writtenFrames = 0;
    bool playing = false;
    std::vector<uint8_t> scratch;
    std::vector<uint8_t> pending;
    size_t pendingOffset = 0;
};

size_t bytesPerSample(int enc) {
    switch (enc) {
        case kEncI16: return 2u;
        case kEncI24: return 3u;
        case kEncI32: return 4u;
        case kEncFloat: return 4u;
        default: return 0u;
    }
}

inline int32_t clamp24(double v) {
    return static_cast<int32_t>(std::clamp(v, -8388608.0, 8388607.0));
}

bool convertToPcm24(const uint8_t *in, size_t frames, int channels, int srcEnc, uint8_t *out) {
    const size_t samples = frames * static_cast<size_t>(channels);
    switch (srcEnc) {
        case kEncI16: {
            const auto *s = reinterpret_cast<const int16_t *>(in);
            for (size_t i = 0; i < samples; ++i) {
                const int32_t v = static_cast<int32_t>(s[i]) << 8;
                out[i * 3u + 0u] = static_cast<uint8_t>(v & 0xff);
                out[i * 3u + 1u] = static_cast<uint8_t>((v >> 8) & 0xff);
                out[i * 3u + 2u] = static_cast<uint8_t>((v >> 16) & 0xff);
            }
            return true;
        }
        case kEncI24: {
            std::memcpy(out, in, samples * 3u);
            return true;
        }
        case kEncI32: {
            const auto *s = reinterpret_cast<const int32_t *>(in);
            for (size_t i = 0; i < samples; ++i) {
                const int32_t v = s[i] >> 8;
                out[i * 3u + 0u] = static_cast<uint8_t>(v & 0xff);
                out[i * 3u + 1u] = static_cast<uint8_t>((v >> 8) & 0xff);
                out[i * 3u + 2u] = static_cast<uint8_t>((v >> 16) & 0xff);
            }
            return true;
        }
        case kEncFloat: {
            const auto *f = reinterpret_cast<const float *>(in);
            for (size_t i = 0; i < samples; ++i) {
                const int32_t v = clamp24(std::nearbyint(static_cast<double>(f[i]) * 8388608.0));
                out[i * 3u + 0u] = static_cast<uint8_t>(v & 0xff);
                out[i * 3u + 1u] = static_cast<uint8_t>((v >> 8) & 0xff);
                out[i * 3u + 2u] = static_cast<uint8_t>((v >> 16) & 0xff);
            }
            return true;
        }
        default:
            return false;
    }
}

void releaseNativeTrack(const PrivateApi &api, void *track) {
    if (!track) return;
    const auto *refBase = reinterpret_cast<const uint8_t *>(track) + api.refBaseOffset;
    api.decStrong(refBase, track);
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeOpen(
    JNIEnv *env, jclass, jint sampleRate, jint channels, jstring jPackage) {
    const PrivateApi &api = getApi();
    if (!api.ready) return -1;
    if (sampleRate <= 0 || (channels != 1 && channels != 2)) return -2;

    std::string pkg;
    if (jPackage) {
        const char *utf = env->GetStringUTFChars(jPackage, nullptr);
        if (utf) {
            pkg.assign(utf);
            env->ReleaseStringUTFChars(jPackage, utf);
        }
    }

    AudioAttributes attrs{};
    attrs.contentType = kAudioContentTypeMusic;
    attrs.usage = kAudioUsageMedia;
    attrs.source = 0;
    attrs.flags = 0;

    void *raw = api.opNew(api.trackSize);
    if (!raw) return -1;
    std::memset(raw, 0, api.trackSize);

    const auto *refBase = reinterpret_cast<const uint8_t *>(raw) + api.refBaseOffset;
    const uint32_t channelMask = (channels == 1) ? kAudioChannelOutMono : kAudioChannelOutStereo;
    const EmptySp emptyMem{};
    int32_t st = -1;

    if (api.useAttributionAbi) {
        AttributionSourceState attr{};
        attr.vptr = api.attrVptr;
        attr.pid = static_cast<int32_t>(getpid());
        attr.uid = static_cast<int32_t>(getuid());
        attr.deviceId = 0;
        if (!pkg.empty()) attr.packageName.emplace(pkg);

        api.ctorAttr(raw, attr);
        api.incStrong(refBase, raw);

        const EmptyWp emptyCb{};
        st = api.setAttr(
            raw,
            kAudioStreamDefault,
            static_cast<uint32_t>(sampleRate),
            kAudioFormatPcm24Packed,
            channelMask,
            /*frameCount=*/0u,
            kAudioOutputFlagDirect,
            emptyCb,
            /*notificationFrames=*/0,
            emptyMem,
            /*threadCanCallJava=*/false,
            /*sessionId=*/0,
            kTransferSync,
            /*offloadInfo=*/nullptr,
            attr,
            &attrs,
            /*doNotReconnect=*/false,
            /*maxRequiredSpeed=*/1.0f,
            /*selectedDeviceId=*/0,
            pkg);
    } else {
        api.ctorLegacy(raw);
        api.incStrong(refBase, raw);

        st = api.setLegacy(
            raw,
            kAudioStreamDefault,
            static_cast<uint32_t>(sampleRate),
            kAudioFormatPcm24Packed,
            channelMask,
            /*frameCount=*/0u,
            kAudioOutputFlagDirect,
            /*callback=*/nullptr,
            /*user=*/nullptr,
            /*notificationFrames=*/0,
            emptyMem,
            /*threadCanCallJava=*/false,
            /*sessionId=*/0,
            kTransferSync,
            /*offloadInfo=*/nullptr,
            static_cast<uint32_t>(getuid()),
            static_cast<int32_t>(getpid()),
            &attrs,
            /*doNotReconnect=*/false,
            /*maxRequiredSpeed=*/1.0f,
            /*selectedDeviceId=*/0);
    }

    if (st != 0) {
        LOGW("AudioTrack::set(DIRECT, %d Hz, ch=%d) failed: %d", sampleRate, channels, st);
        releaseNativeTrack(api, raw);
        return -2;
    }

    if (!api.isDirect(raw)) {
        LOGW("AudioTrack::set succeeded but isDirect() == false");
        api.stop(raw);
        releaseNativeTrack(api, raw);
        return -3;
    }

    auto *qd = new QualcommDirect();
    qd->track = raw;
    qd->channels = channels;
    qd->outFrameBytes = static_cast<size_t>(channels) * 3u;
    qd->halRate = api.getHalSampleRate
        ? api.getHalSampleRate(raw)
        : (api.getSampleRate ? api.getSampleRate(raw) : static_cast<uint32_t>(sampleRate));
    qd->halFormat = api.getHalFormat ? api.getHalFormat(raw) : kAudioFormatPcm24Packed;
    const size_t bufFrames = api.getBufferSizeInFrames(raw);
    qd->bufferFrames = (static_cast<ssize_t>(bufFrames) > 0) ? bufFrames : 0u;

    LOGI("Qualcomm DIRECT opened: req=%d Hz -> hal=%u Hz, halFmt=0x%x, bufFrames=%llu",
         sampleRate, qd->halRate, qd->halFormat,
         static_cast<unsigned long long>(qd->bufferFrames));
    return reinterpret_cast<jlong>(qd);
}

JNIEXPORT jintArray JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeInfo(
    JNIEnv *env, jclass, jlong h) {
    auto *qd = reinterpret_cast<QualcommDirect *>(h);
    jintArray out = env->NewIntArray(3);
    if (!qd || !out) return out;
    const jint values[] = {
        static_cast<jint>(qd->halRate),
        static_cast<jint>(qd->halFormat),
        static_cast<jint>(qd->bufferFrames),
    };
    env->SetIntArrayRegion(out, 0, 3, values);
    return out;
}

JNIEXPORT jint JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeWrite(
    JNIEnv *env, jclass, jlong h, jobject buffer, jint offset, jint size, jint srcEnc, jint srcChannels) {
    auto *qd = reinterpret_cast<QualcommDirect *>(h);
    if (!qd || !qd->track || !buffer || offset < 0 || size < 0) return -22;
    const PrivateApi &api = getApi();
    if (srcChannels != qd->channels) return -22;
    const auto *rawBase = static_cast<const uint8_t *>(env->GetDirectBufferAddress(buffer));
    const jlong capacity = env->GetDirectBufferCapacity(buffer);
    if (!rawBase || capacity < 0 ||
        static_cast<jlong>(offset) > capacity ||
        static_cast<jlong>(size) > capacity - static_cast<jlong>(offset)) {
        return -22;
    }

    if (qd->pendingOffset < qd->pending.size()) {
        const size_t rem = qd->pending.size() - qd->pendingOffset;
        const ssize_t w = api.write(qd->track, qd->pending.data() + qd->pendingOffset, rem, /*blocking=*/false);
        if (w == -EAGAIN || w == -ETIMEDOUT || w == -EINTR) return 0;
        if (w < 0) return static_cast<jint>(w);
        qd->pendingOffset += static_cast<size_t>(w);
        if (qd->pendingOffset < qd->pending.size()) return 0;
        qd->pending.clear();
        qd->pendingOffset = 0;
        qd->writtenFrames += 1u;
    }

    const size_t sampleBytes = bytesPerSample(srcEnc);
    if (sampleBytes == 0u || size <= 0) return 0;
    const size_t inFrameBytes = sampleBytes * static_cast<size_t>(srcChannels);
    const size_t frames = static_cast<size_t>(size) / inFrameBytes;
    if (frames == 0u) return 0;

    const auto *in = rawBase + offset;
    const size_t outBytes = frames * qd->outFrameBytes;
    qd->scratch.resize(outBytes);
    if (!convertToPcm24(in, frames, qd->channels, srcEnc, qd->scratch.data())) return -22;

    const ssize_t written = api.write(qd->track, qd->scratch.data(), outBytes, /*blocking=*/false);
    if (written == -EAGAIN || written == -ETIMEDOUT || written == -EINTR) return 0;
    if (written < 0) return static_cast<jint>(written);
    if (written == 0) return 0;

    const size_t writtenBytes = static_cast<size_t>(written);
    const size_t fullFrames = writtenBytes / qd->outFrameBytes;
    const size_t remBytes = writtenBytes % qd->outFrameBytes;
    qd->writtenFrames += fullFrames;
    if (remBytes != 0u) {
        const size_t frameEnd = (fullFrames + 1u) * qd->outFrameBytes;
        qd->pending.assign(qd->scratch.begin() + static_cast<ptrdiff_t>(writtenBytes),
                           qd->scratch.begin() + static_cast<ptrdiff_t>(frameEnd));
        qd->pendingOffset = 0;
        return static_cast<jint>((fullFrames + 1u) * inFrameBytes);
    }
    return static_cast<jint>(fullFrames * inFrameBytes);
}

JNIEXPORT void JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeStart(JNIEnv *, jclass, jlong h) {
    auto *qd = reinterpret_cast<QualcommDirect *>(h);
    if (!qd || !qd->track) return;
    qd->playing = true;
    getApi().start(qd->track);
}

JNIEXPORT void JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativePause(JNIEnv *, jclass, jlong h) {
    auto *qd = reinterpret_cast<QualcommDirect *>(h);
    if (!qd || !qd->track) return;
    qd->playing = false;
    getApi().pause(qd->track);
}

JNIEXPORT void JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeFlush(JNIEnv *, jclass, jlong h) {
    auto *qd = reinterpret_cast<QualcommDirect *>(h);
    if (!qd || !qd->track) return;
    const PrivateApi &api = getApi();
    const bool wasPlaying = qd->playing;
    api.pause(qd->track);
    api.flush(qd->track);
    qd->pending.clear();
    qd->pendingOffset = 0;
    qd->lastPos32 = 0;
    qd->posHigh = 0;
    qd->writtenFrames = 0;
    if (wasPlaying) api.start(qd->track);
}

JNIEXPORT jlong JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativePlayed(JNIEnv *, jclass, jlong h) {
    auto *qd = reinterpret_cast<QualcommDirect *>(h);
    if (!qd || !qd->track) return 0;
    uint32_t pos32 = 0;
    if (getApi().getPosition(qd->track, &pos32) != 0) {
        return static_cast<jlong>(qd->posHigh + qd->lastPos32);
    }
    if (pos32 < qd->lastPos32 && (qd->lastPos32 - pos32) > 0x80000000u) {
        qd->posHigh += 0x100000000ull;
    }
    qd->lastPos32 = pos32;
    return static_cast<jlong>(qd->posHigh + pos32);
}

JNIEXPORT jboolean JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeHasPending(
    JNIEnv *, jclass, jlong h) {
    auto *qd = reinterpret_cast<QualcommDirect *>(h);
    if (!qd || !qd->track) return JNI_FALSE;
    if (qd->pendingOffset < qd->pending.size()) return JNI_TRUE;
    uint32_t pos32 = 0;
    if (getApi().getPosition(qd->track, &pos32) == 0) {
        if (pos32 < qd->lastPos32 && (qd->lastPos32 - pos32) > 0x80000000u) {
            qd->posHigh += 0x100000000ull;
        }
        qd->lastPos32 = pos32;
    }
    const uint64_t played = qd->posHigh + qd->lastPos32;
    return (qd->writtenFrames > played) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeUnderruns(
    JNIEnv *, jclass, jlong h) {
    auto *qd = reinterpret_cast<QualcommDirect *>(h);
    const PrivateApi &api = getApi();
    if (!qd || !qd->track || !api.getUnderrunCount) return 0;
    return static_cast<jlong>(api.getUnderrunCount(qd->track));
}

JNIEXPORT void JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeRelease(JNIEnv *, jclass, jlong h) {
    auto *qd = reinterpret_cast<QualcommDirect *>(h);
    if (!qd) return;
    const PrivateApi &api = getApi();
    if (qd->track) {
        api.stop(qd->track);
        api.flush(qd->track);
        releaseNativeTrack(api, qd->track);
    }
    delete qd;
}

}  // extern "C"

#else

extern "C" {

JNIEXPORT jlong JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeOpen(
    JNIEnv *, jclass, jint, jint, jstring) {
    return -1;
}

JNIEXPORT jintArray JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeInfo(
    JNIEnv *env, jclass, jlong) {
    return env->NewIntArray(3);
}

JNIEXPORT jint JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeWrite(
    JNIEnv *, jclass, jlong, jobject, jint, jint, jint, jint) {
    return -1;
}

JNIEXPORT void JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeStart(JNIEnv *, jclass, jlong) {}
JNIEXPORT void JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativePause(JNIEnv *, jclass, jlong) {}
JNIEXPORT void JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeFlush(JNIEnv *, jclass, jlong) {}
JNIEXPORT jlong JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativePlayed(JNIEnv *, jclass, jlong) { return 0; }
JNIEXPORT jboolean JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeHasPending(JNIEnv *, jclass, jlong) { return JNI_FALSE; }
JNIEXPORT jlong JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeUnderruns(JNIEnv *, jclass, jlong) { return 0; }
JNIEXPORT void JNICALL Java_com_lastwave_app_playback_QualcommDirectStream_nativeRelease(JNIEnv *, jclass, jlong) {}

}  // extern "C"

#endif
