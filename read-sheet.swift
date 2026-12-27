// Reads a timetable image: finds the table's grid lines, then reads each cell twice with Apple's text recognition.
// Usage: read-sheet image.jpg  ->  JSON {title, footer, rows: [[{a, b, ditto}]]}
import AppKit
import Foundation
import Vision

func fail(_ s: String) -> Never { FileHandle.standardError.write((s + "\n").data(using: .utf8)!); exit(2) }
guard CommandLine.arguments.count > 1, let ns = NSImage(contentsOfFile: CommandLine.arguments[1]),
      let img = ns.cgImage(forProposedRect: nil, context: nil, hints: nil) else { fail("cannot open the image") }
let W = img.width, H = img.height
var px = [UInt8](repeating: 0, count: W * H)
let gray = CGContext(data: &px, width: W, height: H, bitsPerComponent: 8, bytesPerRow: W, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: 0)!
gray.draw(img, in: CGRect(x: 0, y: 0, width: W, height: H))
func p(_ x: Int, _ y: Int) -> Int { Int(px[y * W + x]) }

// Centres of runs where the score passes the limit
func peaks(_ s: [Int], _ limit: Int) -> [Double] {
  var out: [Double] = [], start = -1
  for i in 0...s.count {
    let on = i < s.count && s[i] >= limit
    if on && start < 0 { start = i }
    if !on && start >= 0 { out.append(Double(start + i - 1) / 2); start = -1 }
  }
  return out
}
let g = 6
var cols = [Int](repeating: 0, count: W)
for x in g..<(W - g) { for y in 0..<H where p(x, y) < min(p(x - g, y), p(x + g, y)) - 50 { cols[x] += 1 } }
var v = peaks(cols, (cols.max() ?? 0) * 6 / 10)
guard (12...20).contains(v.count) else { fail("not a timetable: \(v.count) column lines") }
let pitch = zip(v.dropFirst(), v).map { $0 - $1 }.sorted()[(v.count - 1) / 2]
while v.count > 12, v[1] - v[0] > pitch * 1.35 { v.removeFirst() }                      // a decorated page border
while v.count > 12, v.last! - v[v.count - 2] > pitch * 1.35 { v.removeLast() }
guard (12...14).contains(v.count) else { fail("not a timetable: \(v.count) column lines") }
let cw = (v.last! - v[0]) / Double(v.count - 1)
for (q, r) in zip(v.dropFirst(), v) where abs(q - r - cw) > cw * 0.35 { fail("uneven columns") }

let x0 = Int(v[1]), x1 = Int(v[v.count - 2])
var rowsS = [Int](repeating: 0, count: H)
for y in g..<(H - g) { for x in x0..<x1 where p(x, y) < min(p(x, y - g), p(x, y + g)) - 50 { rowsS[y] += 1 } }
let found = peaks(rowsS, (x1 - x0) * 6 / 10)
guard found.count >= 5 else { fail("not a timetable: \(found.count) row lines") }
let rh0 = zip(found.dropFirst(), found).map { $0 - $1 }.sorted()[(found.count - 1) / 2]
// Keep the longest run of lines at an even pitch, and fill in a line that was missed
var h: [Double] = [], run = [found[0]]
for y in found.dropFirst() {
  let k = ((y - run.last!) / rh0).rounded(), last = run.last!
  if k >= 1, k <= 3, abs(y - last - k * rh0) < rh0 * 0.2 { for j in 1...Int(k) { run.append(last + (y - last) * Double(j) / k) } }
  else if y - last > rh0 * 0.3 { if run.count > h.count { h = run }; run = [y] }
}
if run.count > h.count { h = run }
let rh = (h.last! - h[0]) / Double(h.count - 1)
h = [h[0] - rh] + h + [h.last! + rh]

func read(_ r: CGRect, scale: CGFloat, lines: Bool = false) -> String {
  guard let c = img.cropping(to: r) else { return "" }
  let pad: CGFloat = 60, w = Int(CGFloat(c.width) * scale + pad * 2), hh = Int(CGFloat(c.height) * scale + pad * 2)
  let ctx = CGContext(data: nil, width: w, height: hh, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
  ctx.setFillColor(CGColor(gray: 1, alpha: 1)); ctx.fill(CGRect(x: 0, y: 0, width: w, height: hh))
  ctx.interpolationQuality = .high
  ctx.draw(c, in: CGRect(x: pad, y: pad, width: CGFloat(c.width) * scale, height: CGFloat(c.height) * scale))
  let q = VNRecognizeTextRequest()
  q.recognitionLevel = .accurate; q.usesLanguageCorrection = false; q.recognitionLanguages = ["en-US"]
  do { try VNImageRequestHandler(cgImage: ctx.makeImage()!).perform([q]) } catch { fail("text recognition failed: \(error)") }
  let found = (q.results ?? []).sorted { abs($0.boundingBox.midY - $1.boundingBox.midY) > 0.02 ? $0.boundingBox.midY > $1.boundingBox.midY : $0.boundingBox.minX < $1.boundingBox.minX }
  return found.compactMap { $0.topCandidates(1).first?.string }.joined(separator: lines ? "\n" : "")
}

let base = 100.0 / rh   // every sheet is read at the same letter size
func weekday(_ r: Int, _ left: Double) -> Bool {  // is this the Day column of a real row?
  guard h[r] >= 0, h[r + 1] <= Double(H) else { return false }
  let t = read(CGRect(x: left + 4, y: h[r] + 4, width: cw - 8, height: rh - 8), scale: base * 2.6)
  return ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].contains(t)
}
// The outer borders are not always visible: find the first column by where the weekdays are
let mid = h.count / 2
var xs: [Double] = []
for add in 0...(14 - v.count) {
  let t = (0..<add).map { v[0] - cw * Double(add - $0) } + v + (0..<(14 - v.count - add)).map { v.last! + cw * Double($0 + 1) }
  if weekday(mid, t[1]) && weekday(mid - 1, t[1]) { xs = t }
}
guard xs.count == 14 else { fail("not a timetable: no weekday column") }
while h.count > 3, !weekday(0, xs[1]) { h.removeFirst() }          // header line
while h.count > 3, !weekday(h.count - 2, xs[1]) { h.removeLast() } // below the table
let n = h.count - 1
var cells = [[String: Any]](repeating: [:], count: n * 13)
let lock = NSLock()
DispatchQueue.concurrentPerform(iterations: n * 13) { i in
  autoreleasepool {
    let r = i / 13, c = i % 13
    let rect = CGRect(x: xs[c] + 4, y: h[r] + 4, width: xs[c + 1] - xs[c] - 8, height: rh - 8).integral
    // A ditto mark is one narrow mark: measure how wide the ink is
    let X = Int(rect.minX), Y = Int(rect.minY), w = Int(rect.width), hh = Int(rect.height)
    var all: [Int] = []
    for y in Y..<(Y + hh) { for x in X..<(X + w) { all.append(p(x, y)) } }
    let paper = all.sorted()[all.count * 7 / 10]
    var lo = w, hi = -1
    for x in 0..<w { var k = 0; for y in 0..<hh where all[y * w + x] < paper - 80 { k += 1 }; if k >= 2 { lo = min(lo, x); hi = max(hi, x) } }
    let ditto = hi >= lo && Double(hi - lo) < rh * 0.42
    let a = read(rect, scale: base * 2.6), b = read(rect, scale: base * 1.7)
    lock.lock(); cells[i] = ["a": a, "b": b, "ditto": ditto]; lock.unlock()
  }
}
let title = read(CGRect(x: 0, y: 0, width: Double(W), height: h[0]), scale: 1, lines: true)
let footer = read(CGRect(x: 0, y: h[n], width: Double(W), height: Double(H) - h[n]), scale: 1.5, lines: true)
let out: [String: Any] = ["title": title, "footer": footer, "rows": (0..<n).map { Array(cells[$0 * 13..<($0 + 1) * 13]) }]
print(String(data: try! JSONSerialization.data(withJSONObject: out), encoding: .utf8)!)
