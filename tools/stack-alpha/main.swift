// Converts HEVC-with-alpha clips into plain HEVC that Android can decode.
// Output layout: premultiplied color in the top 2/3, alpha as luma in the bottom 1/3.
// Usage: stack-alpha <input.mp4> <output.mp4> <bitrate-bps>
import Accelerate
import AVFoundation
import Foundation
import VideoToolbox

let args = CommandLine.arguments
guard args.count == 4, let bitrate = Int(args[3]) else {
    fputs("usage: stack-alpha <input.mp4> <output.mp4> <bitrate-bps>\n", stderr)
    exit(2)
}
let inputURL = URL(fileURLWithPath: args[1])
let outputURL = URL(fileURLWithPath: args[2])
try? FileManager.default.removeItem(at: outputURL)

let outputWidth = 1920

func fail(_ message: String) -> Never {
    fputs("error: \(message)\n", stderr)
    exit(1)
}

func vBuffer(_ pointer: UnsafeMutableRawPointer, _ width: Int, _ height: Int, _ rowBytes: Int) -> vImage_Buffer {
    vImage_Buffer(data: pointer, height: vImagePixelCount(height), width: vImagePixelCount(width), rowBytes: rowBytes)
}

func run() async throws {
    let asset = AVURLAsset(url: inputURL)
    guard let videoTrack = try await asset.loadTracks(withMediaType: .video).first else { fail("no video track") }
    let audioTrack = try await asset.loadTracks(withMediaType: .audio).first
    let natural = try await videoTrack.load(.naturalSize)
    let frameRate = try await videoTrack.load(.nominalFrameRate)

    // Color height is a multiple of 4 so the alpha strip is exactly half of it.
    let colorHeight = Int((Double(outputWidth) * Double(natural.height) / Double(natural.width) / 4).rounded()) * 4
    let alphaHeight = colorHeight / 2
    let outputHeight = colorHeight + alphaHeight

    let reader = try AVAssetReader(asset: asset)
    let videoOutput = AVAssetReaderTrackOutput(track: videoTrack, outputSettings: [
        kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
    ])
    videoOutput.alwaysCopiesSampleData = false
    reader.add(videoOutput)

    let writer = try AVAssetWriter(outputURL: outputURL, fileType: .mp4)
    writer.shouldOptimizeForNetworkUse = true
    let videoInput = AVAssetWriterInput(mediaType: .video, outputSettings: [
        AVVideoCodecKey: AVVideoCodecType.hevc,
        AVVideoWidthKey: outputWidth,
        AVVideoHeightKey: outputHeight,
        AVVideoColorPropertiesKey: [
            AVVideoColorPrimariesKey: AVVideoColorPrimaries_ITU_R_709_2,
            AVVideoTransferFunctionKey: AVVideoTransferFunction_ITU_R_709_2,
            AVVideoYCbCrMatrixKey: AVVideoYCbCrMatrix_ITU_R_709_2,
        ],
        AVVideoCompressionPropertiesKey: [
            AVVideoAverageBitRateKey: bitrate,
            // Short GOPs keep the opening's frame-accurate seeks responsive.
            AVVideoMaxKeyFrameIntervalKey: 15,
            AVVideoAllowFrameReorderingKey: false,
            AVVideoProfileLevelKey: kVTProfileLevel_HEVC_Main_AutoLevel as String,
        ],
    ])
    videoInput.expectsMediaDataInRealTime = false
    let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: videoInput, sourcePixelBufferAttributes: [
        kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
        kCVPixelBufferWidthKey as String: outputWidth,
        kCVPixelBufferHeightKey as String: outputHeight,
    ])
    writer.add(videoInput)

    var audioOutput: AVAssetReaderTrackOutput?
    var audioInput: AVAssetWriterInput?
    if let audioTrack {
        let output = AVAssetReaderTrackOutput(track: audioTrack, outputSettings: nil)
        reader.add(output)
        let hint = try await audioTrack.load(.formatDescriptions).first
        let input = AVAssetWriterInput(mediaType: .audio, outputSettings: nil, sourceFormatHint: hint)
        input.expectsMediaDataInRealTime = false
        writer.add(input)
        audioOutput = output
        audioInput = input
    }

    guard reader.startReading() else { fail("reader: \(String(describing: reader.error))") }
    guard writer.startWriting() else { fail("writer: \(String(describing: writer.error))") }
    writer.startSession(atSourceTime: .zero)

    let alphaRowBytes = outputWidth * 4
    let alphaScratch = UnsafeMutableRawPointer.allocate(byteCount: alphaRowBytes * alphaHeight, alignment: 64)
    defer { alphaScratch.deallocate() }
    var premultiplied: UnsafeMutableRawPointer?
    var premultipliedBytes = 0
    defer { premultiplied?.deallocate() }

    let group = DispatchGroup()
    var frames = 0

    group.enter()
    videoInput.requestMediaDataWhenReady(on: DispatchQueue(label: "video")) {
        while videoInput.isReadyForMoreMediaData {
            guard let sample = videoOutput.copyNextSampleBuffer() else {
                videoInput.markAsFinished()
                group.leave()
                return
            }
            guard let source = CMSampleBufferGetImageBuffer(sample), let pool = adaptor.pixelBufferPool else {
                fail("missing frame buffer")
            }
            var created: CVPixelBuffer?
            guard CVPixelBufferPoolCreatePixelBuffer(nil, pool, &created) == kCVReturnSuccess, let target = created else {
                fail("pixel buffer pool")
            }
            CVPixelBufferLockBaseAddress(source, .readOnly)
            CVPixelBufferLockBaseAddress(target, [])

            let sourceWidth = CVPixelBufferGetWidth(source)
            let sourceHeight = CVPixelBufferGetHeight(source)
            let sourceRowBytes = CVPixelBufferGetBytesPerRow(source)
            let needed = sourceRowBytes * sourceHeight
            if needed > premultipliedBytes {
                premultiplied?.deallocate()
                premultiplied = UnsafeMutableRawPointer.allocate(byteCount: needed, alignment: 64)
                premultipliedBytes = needed
            }
            var sourceBuffer = vBuffer(CVPixelBufferGetBaseAddress(source)!, sourceWidth, sourceHeight, sourceRowBytes)
            var premultipliedBuffer = vBuffer(premultiplied!, sourceWidth, sourceHeight, sourceRowBytes)
            // BGRA and RGBA both keep alpha last, which is all this call depends on.
            vImagePremultiplyData_RGBA8888(&sourceBuffer, &premultipliedBuffer, vImage_Flags(kvImageNoFlags))

            let targetBase = CVPixelBufferGetBaseAddress(target)!
            let targetRowBytes = CVPixelBufferGetBytesPerRow(target)
            var colorBuffer = vBuffer(targetBase, outputWidth, colorHeight, targetRowBytes)
            vImageScale_ARGB8888(&premultipliedBuffer, &colorBuffer, nil, vImage_Flags(kvImageHighQualityResampling))

            var alphaBuffer = vBuffer(alphaScratch, outputWidth, alphaHeight, alphaRowBytes)
            vImageScale_ARGB8888(&premultipliedBuffer, &alphaBuffer, nil, vImage_Flags(kvImageHighQualityResampling))
            for y in 0..<alphaHeight {
                let from = alphaScratch.advanced(by: y * alphaRowBytes).assumingMemoryBound(to: UInt8.self)
                let to = targetBase.advanced(by: (colorHeight + y) * targetRowBytes).assumingMemoryBound(to: UInt8.self)
                for x in 0..<outputWidth {
                    let alpha = from[x * 4 + 3]
                    to[x * 4] = alpha
                    to[x * 4 + 1] = alpha
                    to[x * 4 + 2] = alpha
                    to[x * 4 + 3] = 255
                }
            }

            CVPixelBufferUnlockBaseAddress(target, [])
            CVPixelBufferUnlockBaseAddress(source, .readOnly)
            if !adaptor.append(target, withPresentationTime: CMSampleBufferGetPresentationTimeStamp(sample)) {
                fail("append: \(String(describing: writer.error))")
            }
            frames += 1
        }
    }

    if let audioInput, let audioOutput {
        group.enter()
        audioInput.requestMediaDataWhenReady(on: DispatchQueue(label: "audio")) {
            while audioInput.isReadyForMoreMediaData {
                guard let sample = audioOutput.copyNextSampleBuffer() else {
                    audioInput.markAsFinished()
                    group.leave()
                    return
                }
                if !audioInput.append(sample) { fail("audio: \(String(describing: writer.error))") }
            }
        }
    }

    await withCheckedContinuation { continuation in
        group.notify(queue: .global()) { continuation.resume() }
    }
    if reader.status == .failed { fail("reader: \(String(describing: reader.error))") }
    await writer.finishWriting()
    if writer.status != .completed { fail("writer: \(String(describing: writer.error))") }
    print("\(inputURL.lastPathComponent): \(frames) frames at \(frameRate) fps, \(outputWidth)x\(outputHeight) (color \(colorHeight), alpha \(alphaHeight))")
}

let done = DispatchSemaphore(value: 0)
Task {
    do { try await run() } catch { fail("\(error)") }
    done.signal()
}
done.wait()
