// Local macOS Vision verifier. Compile with swiftc and set PARSER_OCR_EXECUTABLE.
import AppKit
import Vision
import Foundation
guard CommandLine.arguments.count > 1,
      let image = NSImage(contentsOfFile: CommandLine.arguments[1]),
      let cg = image.cgImage(forProposedRect: nil, context: nil, hints: nil) else { exit(1) }
let request = VNRecognizeTextRequest()
request.recognitionLevel = .accurate
request.usesLanguageCorrection = false
do { try VNImageRequestHandler(cgImage: cg).perform([request]) } catch { exit(1) }
let observations = (request.results ?? []).sorted {
    let a=$0.boundingBox, b=$1.boundingBox
    if abs(a.midY-b.midY)>0.009 { return a.midY>b.midY }
    return a.minX<b.minX
}
if CommandLine.arguments.contains("tsv") {
    print("level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext")
    for (i,item) in observations.enumerated() {
        guard let candidate=item.topCandidates(1).first else { continue }
        let b=item.boundingBox, w=Double(cg.width), h=Double(cg.height)
        let text=candidate.string.replacingOccurrences(of:"\t",with:" ").replacingOccurrences(of:"\n",with:" ")
        print("5\t1\t1\t1\t\(i+1)\t1\t\(Int(b.minX*w))\t\(Int((1-b.maxY)*h))\t\(Int(b.width*w))\t\(Int(b.height*h))\t\(candidate.confidence*100)\t\(text)")
    }
} else {
    var rows: [(Double,[String])] = []
    for item in observations {
        guard let text=item.topCandidates(1).first?.string else { continue }
        let y=Double(item.boundingBox.midY)
        if let last=rows.last, abs(last.0-y)<0.009 {
            rows[rows.count-1].1.append(text)
        } else { rows.append((y,[text])) }
    }
    for row in rows { print(row.1.joined(separator:" ")) }
}
