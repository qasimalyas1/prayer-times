// Reads a PDF timetable: its text, and the Jumu'ah strip, which is a picture, by text recognition.
// Usage: read-pdf file.pdf  ->  JSON {text, jumuah: [[khutbah, salah]]}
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
for (x, width) in [(0.0, 1.0), (0.0, 0.3), (0.1, 0.3), (0.2, 0.3), (0.3, 0.3), (0.4, 0.3), (0.5, 0.3)] {
  let q = VNRecognizeTextRequest(), area = CGRect(x: x, y: 0.22, width: width, height: 0.13)
  q.recognitionLevel = .accurate; q.usesLanguageCorrection = false; q.recognitionLanguages = ["en-US"]
  q.regionOfInterest = area
  try? VNImageRequestHandler(cgImage: image).perform([q])
  for r in q.results ?? [] { if let c = r.topCandidates(1).first {
    let b = r.boundingBox
    found.append((CGRect(x: area.minX + b.minX * area.width, y: b.minY, width: b.width * area.width, height: b.height), c))
  } }
}
func times(_ word: String) -> [(Double, String)]? {
  let re = try! NSRegularExpression(pattern: word + #"\s*[:;.]?\s*(\d{1,2})[:.](\d{2})$"#, options: .caseInsensitive)
  var out: [(Double, String)] = []
  for (b, c) in found {
    let t = c.string.trimmingCharacters(in: .whitespaces)
    guard let m = re.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)) else { continue }
    let v = "\(t[Range(m.range(at: 1), in: t)!]):\(t[Range(m.range(at: 2), in: t)!])"
    if let same = out.first(where: { abs($0.0 - b.midX) < 0.08 }) { if same.1 != v { return nil } } else { out.append((b.midX, v)) }
  }
  return out.sorted { $0.0 < $1.0 }
}
let k = times("KHUTBAH") ?? [], s = times("SALAH") ?? []
let jumuah = k.count == s.count ? zip(k, s).map { [$0.1, $1.1] } : []
print(String(data: try! JSONSerialization.data(withJSONObject: ["text": page.string ?? "", "jumuah": jumuah]), encoding: .utf8)!)
