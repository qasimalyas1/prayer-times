// Reads a PDF timetable: its text, and the Jumu'ah strip, which is a picture, by text recognition.
// Usage: read-pdf file.pdf  ->  JSON {text, jumuah: [khutbah]}
import AppKit
import Foundation
import PDFKit
import Vision

guard CommandLine.arguments.count > 1, let pdf = PDFDocument(url: URL(fileURLWithPath: CommandLine.arguments[1])), let page = pdf.page(at: 0) else {
  FileHandle.standardError.write("not a timetable: cannot open the PDF\n".data(using: .utf8)!); exit(2)
}
let box = page.bounds(for: .mediaBox), scale = 2200 / box.width
let w = Int(box.width * scale), h = Int(box.height * scale)
let ctx = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
ctx.setFillColor(CGColor(gray: 1, alpha: 1)); ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))
ctx.scaleBy(x: scale, y: scale); ctx.translateBy(x: -box.minX, y: -box.minY)
page.draw(with: .mediaBox, to: ctx)
let image = ctx.makeImage()!
// The strip is just below the table. It is read whole and in overlapping parts, since one pass can miss small text
var found: [(CGRect, VNRecognizedText)] = []
for (x, width) in [(0.0, 1.0), (0.0, 0.3), (0.1, 0.3), (0.2, 0.3), (0.3, 0.3), (0.4, 0.3), (0.5, 0.3), (0.6, 0.4), (0.0, 0.5), (0.5, 0.5)] {
  let q = VNRecognizeTextRequest(), area = CGRect(x: x, y: 0.22, width: width, height: 0.13)
  q.recognitionLevel = .accurate; q.usesLanguageCorrection = false; q.recognitionLanguages = ["en-US"]
  q.regionOfInterest = area
  try? VNImageRequestHandler(cgImage: image).perform([q])
  for r in q.results ?? [] { if let c = r.topCandidates(1).first {
    let b = r.boundingBox
    found.append((CGRect(x: area.minX + b.minX * area.width, y: b.minY, width: b.width * area.width, height: b.height), c))
  } }
}
// "JUMU'AH KHUTBAH WILL BEGIN AT 12:30PM | SECOND ... 1:30PM". Each time must be read the same way at least twice
let re = try! NSRegularExpression(pattern: #"BEGIN\s*AT\s*(\d{1,2})[:.](\d{2})\s*PM"#, options: .caseInsensitive)
var count: [String: Int] = [:]
for (_, c) in found {
  let t = c.string
  for m in re.matches(in: t, range: NSRange(t.startIndex..., in: t)) {
    count["\(t[Range(m.range(at: 1), in: t)!]):\(t[Range(m.range(at: 2), in: t)!])", default: 0] += 1
  }
}
func order(_ t: String) -> Int { let p = t.split(separator: ":").map { Int($0)! }; return p[0] % 12 * 60 + p[1] }
let jumuah = count.values.contains { $0 < 2 } ? [] : count.keys.sorted { order($0) < order($1) }
print(String(data: try! JSONSerialization.data(withJSONObject: ["text": page.string ?? "", "jumuah": jumuah]), encoding: .utf8)!)
