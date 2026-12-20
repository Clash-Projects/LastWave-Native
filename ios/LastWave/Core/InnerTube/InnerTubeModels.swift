import Foundation

public struct PlayerClient: Sendable, Hashable {
    public let id: String
    public let name: String
    public let version: String
    public let apiKey: String
    public let userAgent: String
    public let osName: String?
    public let osVersion: String?
    public let deviceMake: String?
    public let deviceModel: String?
    public let androidSdkVersion: String?
    public let platform: String?
    public let loginSupported: Bool
    public let loginRequired: Bool
    public let includeUserAgentInContext: Bool
    public let useMusicPlayerEndpoint: Bool
    public let isProgressiveOnly: Bool

    public init(
        name: String,
        version: String,
        apiKey: String,
        userAgent: String,
        osName: String? = nil,
        osVersion: String? = nil,
        deviceMake: String? = nil,
        deviceModel: String? = nil,
        androidSdkVersion: String? = nil,
        id: String? = nil,
        platform: String? = nil,
        loginSupported: Bool = false,
        loginRequired: Bool = false,
        includeUserAgentInContext: Bool = false,
        useMusicPlayerEndpoint: Bool = false,
        isProgressiveOnly: Bool = false
    ) {
        self.id = id ?? name
        self.name = name
        self.version = version
        self.apiKey = apiKey
        self.userAgent = userAgent
        self.osName = osName
        self.osVersion = osVersion
        self.deviceMake = deviceMake
        self.deviceModel = deviceModel
        self.androidSdkVersion = androidSdkVersion
        self.platform = platform
        self.loginSupported = loginSupported
        self.loginRequired = loginRequired
        self.includeUserAgentInContext = includeUserAgentInContext
        self.useMusicPlayerEndpoint = useMusicPlayerEndpoint
        self.isProgressiveOnly = isProgressiveOnly
    }

    public var key: String { "\(id)@\(version)" }

    /// Exact catalog ported from InnerTubeMusicModels.kt.
    /// IOS-family clients are intentionally excluded from audio resolution per AGENTS.md (GVS token requirement).
    public static let audioCatalog: [PlayerClient] = [
        PlayerClient(
            name: "VISIONOS",
            version: "0.1",
            apiKey: "AIzaSyB-63vPrdThhKuerbB2N_l7Kwwcxj6yUAc",
            userAgent: "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_6) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15",
            osName: "VISION_OS",
            osVersion: "1.3",
            deviceMake: "Apple",
            deviceModel: "RealityDevice14,1",
            platform: "MOBILE",
            useMusicPlayerEndpoint: true
        ),
        PlayerClient(
            name: "VISIONOS",
            version: "1.02",
            apiKey: "AIzaSyB-63vPrdThhKuerbB2N_l7Kwwcxj6yUAc",
            userAgent: "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
            osName: "visionOS",
            osVersion: "26.5.23O471",
            deviceMake: "Apple",
            deviceModel: "RealityDevice17,1",
            id: "VISIONOS_1_02",
            useMusicPlayerEndpoint: true
        ),
        PlayerClient(
            name: "ANDROID_VR",
            version: "1.65.10",
            apiKey: "AIzaSyD-p045F_WzU-vA_YgX20SCx4KAo",
            userAgent: "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            osName: "Android",
            osVersion: "12L",
            deviceMake: "Oculus",
            deviceModel: "Quest 3",
            androidSdkVersion: "32",
            includeUserAgentInContext: true,
            useMusicPlayerEndpoint: true
        ),
        PlayerClient(
            name: "TVHTML5_SIMPLY",
            version: "1.0",
            apiKey: "AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU",
            userAgent: "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.30.1034943-gold (unlike Gecko), Unknown_TV_Unknown_0/Unknown (Unknown, Unknown)",
            useMusicPlayerEndpoint: true
        ),
        PlayerClient(
            name: "ANDROID_MUSIC",
            version: "8.25.52",
            apiKey: "AIzaSyA8eiZmM1FaDVjRy-df2KTyQ_vz_yYM39w",
            userAgent: "com.google.android.apps.youtube.music/8.25.52 (Linux; U; Android 14) gzip",
            osName: "Android",
            osVersion: "14",
            androidSdkVersion: "34",
            includeUserAgentInContext: true
        ),
        PlayerClient(
            name: "TVHTML5",
            version: "7.20260707.07.00",
            apiKey: "AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU",
            userAgent: "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.30.1034943-gold (unlike Gecko), Unknown_TV_Unknown_0/Unknown (Unknown, Unknown)",
            loginSupported: true,
            includeUserAgentInContext: true
        ),
        PlayerClient(
            name: "WEB_REMIX",
            version: InnerTubeConstants.fallbackWebVersion,
            apiKey: InnerTubeConstants.fallbackWebKey,
            userAgent: InnerTubeConstants.webUserAgent,
            loginSupported: true
        ),
    ]
}

public enum InnerTubeConstants {
    public static let musicOrigin = "https://music.youtube.com"
    public static let youtubeOrigin = "https://www.youtube.com"
    public static let musicAPI = "https://music.youtube.com/youtubei/v1"
    public static let youtubeAPI = "https://www.youtube.com/youtubei/v1"
    public static let webUserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    public static let fallbackWebKey = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
    public static let fallbackWebVersion = "1.20260707.12.00"

    // Browse IDs
    public static let homeBrowseID = "FEmusic_home"
    public static let libraryPlaylistsBrowseID = "FEmusic_liked_playlists"
    public static let historyBrowseID = "FEmusic_history"
    public static let likedBrowseID = "VLLM"
    public static let newReleasesBrowseID = "FEmusic_new_releases"
    public static let chartsBrowseID = "FEmusic_charts"
    public static let podcastsBrowseID = "FEmusic_podcasts"

    // Search filter params
    public static let songSearchFilter = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="
    public static let videoSearchFilter = "EgWKAQIQAWoKEAkQBRAKEAMQBA=="
    public static let artistSearchFilter = "EgWKAQIgAWoKEAkQBRAKEAMQBA=="
    public static let albumSearchFilter = "EgWKAQIYAWoKEAkQBRAKEAMQBA=="
    public static let playlistSearchFilter = "EgWKAQIoAWoKEAkQBRAKEAMQBA=="
    public static let podcastEpisodesSearchFilter = "EgWKAQJIAWoSEBEQAxAQEAUQChAOEAkQBBAV"

    public static let clientCooldownMs: Int64 = 60_000
    public static let urlExpiryMarginMs: Int64 = 120_000
    public static let streamTTLMs: Int64 = 4 * 60 * 60 * 1000
    public static let maxContinuationPages = 600
    public static let confirmedUnavailableReasons = [
        "video has been removed", "video has been deleted", "video was removed",
        "video was deleted", "this video is private", "this is a private video",
        "not available in your country", "blocked in your country", "copyright claim"
    ]
}

public struct YouTubeAudioStream: Sendable, Equatable {
    public let videoId: String
    public let url: URL
    public let itag: Int?
    public let mimeType: String?
    public let codec: String?
    public let bitrate: Int
    public let sampleRateHz: Int?
    public let durationMs: Int64?
    public let contentLength: Int64?
    public let isAdaptive: Bool
    public let clientProfile: String
    public let authScope: String
    public let requestHeaders: [String: String]
    public let expiresAtEpochMs: Int64?
    public let userAgent: String
    public let isDRC: Bool

    public func isFresh(cachedAtMs: Int64, nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)) -> Bool {
        if let exp = expiresAtEpochMs {
            return exp - nowMs > InnerTubeConstants.urlExpiryMarginMs
        }
        return nowMs - cachedAtMs < 5 * 60 * 1000
    }
}

public struct YouTubePlaylistResult: Sendable {
    public let id: String
    public let title: String
    public let author: String?
    public let artworkURL: String?
    public let trackCount: Int
    public let tracks: [PlayableTrack]
    public let isComplete: Bool
}

public struct YtAccountInfo: Sendable, Equatable {
    public let accountName: String
    public let channelHandle: String?
    public let photoURL: String?
}

public struct YtConnection: Sendable, Codable, Equatable {
    public let cookies: [String: String]
    public let accountName: String
    public let channelHandle: String?
    public let photoURL: String?
    public let onBehalfOfUser: String?
    public let authUserIndex: Int?
    public let pageId: String

    public var isConnected: Bool {
        let hasSAPISID = cookies["SAPISID"] != nil || cookies["__Secure-3PAPISID"] != nil || cookies["APISID"] != nil
        let hasSID = cookies["SID"] != nil || cookies["__Secure-3PSID"] != nil
        return hasSAPISID && hasSID
    }

    public static let disconnected = YtConnection(
        cookies: [:], accountName: "", channelHandle: nil, photoURL: nil,
        onBehalfOfUser: nil, authUserIndex: nil, pageId: ""
    )
}

public enum InnerTubeError: Error, LocalizedError, Sendable {
    case invalidResponse
    case noPlayableStream(String)
    case unplayable(String)
    case httpError(Int)

    public var errorDescription: String? {
        switch self {
        case .invalidResponse: return "Unexpected InnerTube response format"
        case .noPlayableStream(let id): return "No playable audio stream found for \(id)"
        case .unplayable(let reason): return reason
        case .httpError(let code): return "InnerTube HTTP \(code)"
        }
    }
}
