import Foundation

public enum LRCParser {
    private static let offsetRegex = try! NSRegularExpression(pattern: #"^\[offset:\s*([-+]?\d+)\s*\]$"#, options: [.caseInsensitive])
    private static let lineStampRegex = try! NSRegularExpression(pattern: #"\[(\d{1,3}):(\d{2})(?:[.,](\d{1,3}))?\]"#)
    private static let wordStampRegex = try! NSRegularExpression(pattern: #"<(\d{1,3}):(\d{2})(?:[.,](\d{1,3}))?>"#)

    public static func isRTLText(_ text: String) -> Bool {
        var rtl = 0; var ltr = 0; var firstStrongRTL: Bool?
        for scalar in text.unicodeScalars {
            let v = scalar.value
            let isRTL = (0x0590...0x08FF).contains(v) || (0xFB1D...0xFDFF).contains(v) || (0xFE70...0xFEFF).contains(v)
            let isLTR = (0x0041...0x005A).contains(v) || (0x0061...0x007A).contains(v) || (0x00C0...0x024F).contains(v)
            if isRTL { if firstStrongRTL == nil { firstStrongRTL = true }; rtl += 1 }
            else if isLTR { if firstStrongRTL == nil { firstStrongRTL = false }; ltr += 1 }
        }
        return (firstStrongRTL == true) || (rtl > 0 && rtl >= ltr)
    }

    public static func parseLrc(_ lrcContent: String) -> [LyricLine] {
        struct Raw { let timeMs: Int64; let body: String }
        var raws: [Raw] = []
        var offsetMs: Int64 = 0

        for rawLine in lrcContent.components(separatedBy: .newlines) {
            let trimmed = rawLine.trimmingCharacters(in: .whitespaces)
            if trimmed.isEmpty { continue }
            let ns = trimmed as NSString
            let fullRange = NSRange(location: 0, length: ns.length)
            if let om = offsetRegex.firstMatch(in: trimmed, range: fullRange),
               let r = Range(om.range(at: 1), in: trimmed),
               let val = Int64(trimmed[r]) {
                offsetMs = val; continue
            }
            let matches = lineStampRegex.matches(in: trimmed, range: fullRange)
            if matches.isEmpty { continue }
            let body = lineStampRegex.stringByReplacingMatches(in: trimmed, range: fullRange, withTemplate: "")
            for m in matches {
                let total = max(0, stampToMs(ns: ns, match: m) + offsetMs)
                raws.append(Raw(timeMs: total, body: body))
            }
        }
        raws.sort { $0.timeMs < $1.timeMs }

        let enhancedBg = raws.map { raw -> Bool in
            let ns = raw.body as NSString
            let hasWord = wordStampRegex.firstMatch(in: raw.body, range: NSRange(location: 0, length: ns.length)) != nil
            let plain = wordStampRegex.stringByReplacingMatches(in: raw.body, range: NSRange(location: 0, length: ns.length), withTemplate: "").trimmingCharacters(in: .whitespaces)
            return hasWord && isBackgroundVocal(plain)
        }

        var result: [LyricLine] = []
        for (idx, raw) in raws.enumerated() {
            var nextIdx = idx + 1
            if !enhancedBg[idx] { while nextIdx < raws.count && enhancedBg[nextIdx] { nextIdx += 1 } }
            let nextStart = nextIdx < raws.count ? raws[nextIdx].timeMs : nil
            let bodyNS = raw.body as NSString
            let bodyRange = NSRange(location: 0, length: bodyNS.length)
            let clean = decodeEntities(wordStampRegex.stringByReplacingMatches(in: raw.body, range: bodyRange, withTemplate: "").trimmingCharacters(in: .whitespaces))
            let isBg = isBackgroundVocal(clean)
            let display = isBg ? stripBackgroundParens(clean) : clean
            let syllables = parseWordRuns(body: raw.body, lineTimeMs: raw.timeMs, nextStartMs: nextStart, forceBg: isBg)
            if !syllables.isEmpty {
                let start = min(raw.timeMs, syllables.first?.timeMs ?? raw.timeMs)
                let end = nextStart ?? (syllables.map { $0.timeMs + $0.durationMs }.max() ?? start)
                result.append(LyricLine(
                    id: "\(idx)|\(start)",
                    timeMs: start,
                    durationMs: max(0, end - start),
                    text: display.isEmpty ? syllables.map(\.text).joined(separator: " ") : display,
                    syllables: syllables,
                    role: isBg ? .backgroundSubline : .leadLeft,
                    isRTL: isRTLText(display)
                ))
            } else {
                let dur = max(0, (nextStart ?? raw.timeMs) - raw.timeMs)
                let bgSyl = (isBg && !display.isEmpty) ? [LyricSyllable(timeMs: raw.timeMs, durationMs: dur > 0 ? dur : 4000, text: display, isBackground: true)] : []
                result.append(LyricLine(
                    id: "\(idx)|\(raw.timeMs)",
                    timeMs: raw.timeMs,
                    durationMs: dur,
                    text: display,
                    syllables: bgSyl,
                    role: isBg ? .backgroundSubline : .leadLeft,
                    isRTL: isRTLText(display)
                ))
            }
        }
        return result.sorted { $0.timeMs < $1.timeMs }
    }

    public static func toLrc(_ lines: [LyricLine]) -> String {
        lines.flatMap { line -> [String] in
            let voiced = line.syllables.filter { !$0.text.trimmingCharacters(in: .whitespaces).isEmpty }
            if voiced.isEmpty { return ["[\(lrcStamp(line.timeMs))]\(line.text)"] }
            let lead = voiced.filter { !$0.isBackground }
            let bg = voiced.filter(\.isBackground)
            var rows: [String] = []
            if !lead.isEmpty { rows.append(wordRow(rowTimeMs: line.timeMs, words: lead, open: "", close: "")) }
            if !bg.isEmpty { rows.append(wordRow(rowTimeMs: bg[0].timeMs, words: bg, open: "(", close: ")")) }
            return rows
        }.joined(separator: "\n")
    }

    private static func wordRow(rowTimeMs: Int64, words: [LyricSyllable], open: String, close: String) -> String {
        var out = "[\(lrcStamp(rowTimeMs))]"
        for (i, w) in words.enumerated() {
            if i > 0 && !w.appendToPrevious { out += " " }
            out += "<\(lrcStamp(w.timeMs))>"
            if i == 0 { out += open }
            out += w.text.trimmingCharacters(in: .whitespacesAndNewlines)
            if i == words.count - 1 { out += close }
        }
        return out
    }

    private static func parseWordRuns(body: String, lineTimeMs: Int64, nextStartMs: Int64?, forceBg: Bool) -> [LyricSyllable] {
        let ns = body as NSString
        let matches = wordStampRegex.matches(in: body, range: NSRange(location: 0, length: ns.length))
        guard !matches.isEmpty else { return [] }
        var out: [LyricSyllable] = []
        for (i, m) in matches.enumerated() {
            let startMs = stampToMs(ns: ns, match: m)
            let tokenStart = m.range.location + m.range.length
            let tokenEnd = (i + 1 < matches.count) ? matches[i + 1].range.location : ns.length
            let rawToken = ns.substring(with: NSRange(location: tokenStart, length: max(0, tokenEnd - tokenStart)))
            let text = decodeEntities(rawToken.trimmingCharacters(in: .whitespaces))
            guard !text.isEmpty else { continue }
            let endMs = (i + 1 < matches.count) ? stampToMs(ns: ns, match: matches[i + 1]) : (nextStartMs ?? (startMs + 600))
            out.append(LyricSyllable(timeMs: startMs, durationMs: max(80, endMs - startMs), text: text, isBackground: forceBg, appendToPrevious: rawToken.first?.isWhitespace == false && i > 0))
        }
        return out
    }

    private static func stampToMs(ns: NSString, match: NSTextCheckingResult) -> Int64 {
        let minVal = Int64(ns.substring(with: match.range(at: 1))) ?? 0
        let secVal = Int64(ns.substring(with: match.range(at: 2))) ?? 0
        var msVal: Int64 = 0
        if match.range(at: 3).location != NSNotFound {
            let frac = ns.substring(with: match.range(at: 3))
            if frac.count == 1 { msVal = (Int64(frac) ?? 0) * 100 }
            else if frac.count == 2 { msVal = (Int64(frac) ?? 0) * 10 }
            else { msVal = Int64(String(frac.prefix(3))) ?? 0 }
        }
        return minVal * 60_000 + secVal * 1000 + msVal
    }

    private static func lrcStamp(_ ms: Int64) -> String {
        let c = max(0, ms)
        return String(format: "%02d:%02d.%02d", c / 60_000, (c / 1000) % 60, (c / 10) % 100)
    }

    private static func isBackgroundVocal(_ text: String) -> Bool {
        text.count >= 3 && ((text.hasPrefix("(") && text.hasSuffix(")")) || (text.hasPrefix("（") && text.hasSuffix("）")))
    }

    private static func stripBackgroundParens(_ text: String) -> String {
        String(text.dropFirst().dropLast()).trimmingCharacters(in: .whitespaces)
    }

    private static func decodeEntities(_ s: String) -> String {
        s.replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&quot;", with: "\"")
            .replacingOccurrences(of: "&#39;", with: "'")
            .replacingOccurrences(of: "&apos;", with: "'")
    }
}
