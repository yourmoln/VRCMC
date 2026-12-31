package com.vrcmc.app

import kotlin.math.max
import kotlin.math.sqrt
import kotlinx.coroutines.channels.Channel

private const val minimumFinalSpeechMillis = 120
private const val speechLeadInMillis = 600
private const val streamLeadInMillis = 120
private const val resumeWindowMillis = 1_200

/** Identifies continuations by microphone timing, independent of network latency. */
internal class VoicePhrase

/** A provider can require a new connection while the same person is still speaking. */
internal class VoiceStream(val phrase: VoicePhrase?) {
    val frames = Channel<ByteArray>(128)
    var continues = false
        private set

    fun close(continuing: Boolean = false) {
        continues = continuing
        frames.close()
    }
}

internal data class VoiceAudioChunk(
    val wav: ByteArray?,
    val overlapSamples: Int,
    val isFinal: Boolean,
    val phrase: VoicePhrase? = null,
)

internal class VoiceCaptureProcessor(
    private val config: VoiceInputConfig,
    private val onSpeechState: (Boolean) -> Unit,
    private val onPartial: (ByteArray) -> Unit,
    private val onFinal: (ByteArray) -> Unit,
    private val onNoSpeech: () -> Unit,
    private val onAutoStop: () -> Unit,
    private val stopOnSilence: Boolean = true,
    private val continuous: Boolean = false,
    private val emitPartials: Boolean = true,
    private val speechDetector: ((ByteArray) -> Boolean)? = null,
    private val onChunk: ((VoiceAudioChunk) -> Unit)? = null,
    private val onStream: ((VoiceStream) -> Unit)? = null,
    private val alwaysInterpretation: Boolean = false,
) {
    private val sampleRate = config.sampleRate
    private val frameDurationMillis = if (speechDetector == null) 30 else 32
    private val frameBytes = (sampleRate * frameDurationMillis / 1_000) * 2
    private val tailDetector = if (speechDetector == null) VoiceTailDetector(sampleRate, frameBytes / 2) else null
    private val activationFrameCount = max(1, config.vadActivationMillis / frameDurationMillis)
    private val minimumSpeechSamples = sampleRate * config.partialMinSpeechMillis / 1_000
    private val minimumFinalSpeechSamples = sampleRate * minimumFinalSpeechMillis / 1_000
    private val partialIntervalFrames = max(1, config.partialIntervalMillis / frameDurationMillis)
    private val maxSegmentFrames = max(1, config.maxSegmentSeconds * 1_000 / frameDurationMillis)
    // The activation window is part of the word. Reserve a separate lead-in before it.
    private val preRollFrameCount = minOf(maxSegmentFrames, activationFrameCount + speechLeadInMillis / frameDurationMillis)
    private val overlapFrames = minOf(640 / frameDurationMillis, maxSegmentFrames / 2)
    private var pending = ByteArray(0)
    private val activationWindow = ArrayDeque<Boolean>()
    private val preRoll = ArrayDeque<ByteArray>()
    private val segment = mutableListOf<ByteArray>()
    private var inSpeech = false
    private var finished = false
    private var trailingSilenceFrames = 0
    private var speechSamples = 0
    private var framesSincePartial = 0
    // Until we have measured the room, honor the configured gate even on a quiet mic.
    private var noiseFloor = 0.0
    private var highNoiseFrames = 0
    private var steadyRms = 0.0
    private var steadyCrossings = 0.0
    private var steadyFrames = 0
    private var hasEmittedChunks = false
    private var chunkOverlapSamples = 0
    private var stream: VoiceStream? = null
    private var sentFrames = 0
    private var segmentFrames = 0
    private var phrase: VoicePhrase? = null
    private var framesAfterEnd = 0

    fun accept(pcm: ByteArray) {
        if (finished || pcm.isEmpty()) return
        pending += pcm
        var offset = 0
        while (pending.size - offset >= frameBytes && !finished) {
            processFrame(pending.copyOfRange(offset, offset + frameBytes))
            offset += frameBytes
        }
        pending = if (offset == 0) pending else pending.copyOfRange(offset, pending.size)
    }

    fun finish() {
        if (finished) return
        if (inSpeech) {
            // Mute / stop can fall between analysis frames. Preserve the remaining PCM16
            // without feeding a short frame to a fixed-size speech detector.
            if (pending.size >= 2) {
                val tail = pending.copyOf(pending.size - pending.size % 2)
                segment += tail
                if (onStream != null) streamPendingFrames()
            }
            finalizeSpeech(autoStop = false)
        } else {
            finished = true
            onNoSpeech()
        }
        finished = true
    }

    private fun processFrame(frame: ByteArray) {
        val metrics = frameMetrics(frame)
        if (speechDetector == null) trackSteadyBackground(metrics)
        // Hysteresis: a quiet syllable can continue a phrase without being loud enough
        // to start a new one. Keep both gates above the observed background.
        val resuming = !inSpeech && phrase != null && framesAfterEnd * frameDurationMillis < resumeWindowMillis
        val startThreshold = if (resuming) max(config.vadMinRms * 0.45, noiseFloor * 1.8)
            else max(config.vadMinRms, noiseFloor * 2.5)
        val minimumRms = if (inSpeech) config.vadMinRms * 0.25 else config.vadMinRms
        val voiced = metrics.zeroCrossingRate in 0.004..0.38
        // Run the recurrent detector on quiet frames too, so its context never retains old speech.
        val detectedSpeech = speechDetector?.invoke(frame)
        val speechLike = if (detectedSpeech != null) {
            detectedSpeech && metrics.rms >= minimumRms
        } else if (inSpeech) {
            // A voiced onset has already been confirmed. Soft vowels and high-crossing
            // fricatives are still audio, even if they couldn't start a new utterance.
            metrics.rms > max(config.vadMinRms * 0.08, max(0.00035, noiseFloor * 1.25))
        } else {
            metrics.rms >= startThreshold && (voiced || metrics.rms >= startThreshold * 2.2)
        }

        if (!inSpeech) {
            // Sibilants can exceed the start gate but fail the zero-crossing test.
            // Only count such sounds as ambient noise if they persist.
            highNoiseFrames = if (!speechLike && metrics.rms >= startThreshold) highNoiseFrames + 1 else 0
            if (!speechLike && (highNoiseFrames == 0 || highNoiseFrames * frameDurationMillis > 150)) {
                val rate = if (voiced && metrics.rms > noiseFloor) 0.02 else 0.05
                noiseFloor += (metrics.rms - noiseFloor) * rate
            }
        }
        activationWindow.addLast(speechLike)
        while (activationWindow.size > activationFrameCount) activationWindow.removeFirst()

        if (!inSpeech) {
            preRoll.addLast(frame)
            if (phrase != null) framesAfterEnd++
            // Only expired pre-roll is safely outside the word being detected.
            if (preRoll.size > preRollFrameCount) {
                val expired = preRoll.removeFirst()
                tailDetector?.observeBackground(expired)
            }
            val ratio = activationWindow.count { it }.toDouble() / activationWindow.size
            if (activationWindow.size == activationFrameCount && ratio >= config.vadSpeechRatio) {
                inSpeech = true
                tailDetector?.resetEvidence()
                if (alwaysInterpretation) {
                    // Count from the first audible frame, not the later trigger or
                    // the ASR response. Soft starts can occupy most of the pre-roll.
                    val onset = preRoll.indexOfFirst { audible(frameMetrics(it).rms) }
                    val leadFrames = if (onset < 0) 0 else preRoll.size - onset
                    if (phrase == null || (framesAfterEnd - leadFrames) * frameDurationMillis > resumeWindowMillis) {
                        phrase = VoicePhrase()
                    }
                }
                if (onStream != null) {
                    // Trim only leading background, not the soft consonants before activation.
                    val padding = activationFrameCount + streamLeadInMillis / frameDurationMillis
                    while (preRoll.size > padding && !audible(frameMetrics(preRoll.first()).rms)) {
                        preRoll.removeFirst()
                    }
                }
                segment.addAll(preRoll)
                preRoll.clear()
                speechSamples = activationWindow.count { it } * (frameBytes / 2)
                trailingSilenceFrames = 0
                framesSincePartial = 0
                onSpeechState(true)
                segmentFrames = segment.size
                if (onStream != null) streamPendingFrames()
            }
            return
        }

        // VAD controls session boundaries only. Preserve the original PCM throughout
        // the phrase, including quiet syllables and the full trailing pause.
        segment += frame
        segmentFrames++
        framesSincePartial++
        if (speechLike) tailDetector?.resetEvidence()
        // A soft ending may extend a confirmed utterance, including the first
        // samples after a file boundary, but cannot start a billable request.
        val weakSpeech = !speechLike &&
            (speechSamples >= minimumFinalSpeechSamples || hasEmittedChunks) &&
            tailDetector?.continues(frame) == true
        if (speechLike || weakSpeech) {
            speechSamples += frameBytes / 2
            trailingSilenceFrames = 0
        } else {
            trailingSilenceFrames++
        }

        // When a possible consonant starts exactly at the deadline, allow the
        // following frame to confirm it. Ordinary silence has no extra wait.
        val confirmationMillis = if (tailDetector?.pendingOnset == true) frameDurationMillis else 0
        val endOfPhrase = trailingSilenceFrames * frameDurationMillis >= config.tailSilenceMillis + confirmationMillis
        if (onStream != null) {
            streamPendingFrames()
        } else if (
            emitPartials && speechSamples >= minimumSpeechSamples &&
                framesSincePartial >= partialIntervalFrames &&
                !endOfPhrase
        ) {
            framesSincePartial = 0
            onPartial(currentWav())
        }

        if (stopOnSilence || continuous) {
            when {
                endOfPhrase -> finalizeSpeech(autoStop = true)
                segmentFrames >= maxSegmentFrames && !(alwaysInterpretation && onStream != null) -> {
                    if (onChunk != null && continuous) emitContinuationChunk()
                    else finalizeSpeech(autoStop = true)
                }
            }
        }
    }

    // If the user speaks as soon as the mic opens, there may be no room tone to
    // measure beforehand. Don't let a steady hum keep the lower release gate open.
    private fun trackSteadyBackground(metrics: FrameMetrics) {
        val rms = metrics.rms
        val crossings = metrics.zeroCrossingRate
        val possibleHum = rms < config.vadMinRms ||
            (rms < config.vadMinRms * 2.2 && crossings !in 0.004..0.38)
        if (!inSpeech || !possibleHum || rms <= noiseFloor) {
            steadyFrames = 0
            return
        }
        if (steadyFrames == 0 || rms !in (steadyRms * 0.8)..(steadyRms * 1.2) ||
            kotlin.math.abs(crossings - steadyCrossings) > 0.05
        ) {
            steadyRms = rms
            steadyCrossings = crossings
            steadyFrames = 0
        }
        steadyFrames++
        if (steadyFrames * frameDurationMillis >= 600) noiseFloor = steadyRms
    }

    private fun audible(rms: Double) = rms > max(0.00035, noiseFloor * 1.2)

    private fun streamPendingFrames() {
        if (speechSamples < minimumFinalSpeechSamples) return
        for (frame in segment) {
            // Let a finishing phrase keep its last frames on the same connection.
            if (alwaysInterpretation && sentFrames >= maxSegmentFrames && trailingSilenceFrames == 0) {
                stream?.close(continuing = true)
                stream = null
            }
            val output = stream ?: VoiceStream(phrase).also {
                sentFrames = 0
                stream = it
                onStream?.invoke(it)
            }
            if (output.frames.trySend(frame).isFailure) {
                output.frames.close(IllegalStateException("PCM backlog"))
                break
            }
            sentFrames++
        }
        segment.clear()
    }

    private fun emitContinuationChunk() {
        if (speechSamples >= minimumSpeechSamples || (hasEmittedChunks && speechSamples > 0)) {
            onChunk?.invoke(VoiceAudioChunk(currentWav(), chunkOverlapSamples, isFinal = false, phrase = phrase))
            hasEmittedChunks = true
        }
        // Keep speech state and enough audio context to recover a word crossing the boundary.
        val overlap = segment.takeLast(overlapFrames)
        segment.clear()
        segment.addAll(overlap)
        segmentFrames = segment.size
        chunkOverlapSamples = if (hasEmittedChunks) overlap.size * frameBytes / 2 else 0
        speechSamples = 0
        framesSincePartial = 0
    }

    private fun finalizeSpeech(autoStop: Boolean) {
        if (finished) return
        finished = true
        inSpeech = false
        onSpeechState(false)
        if (alwaysInterpretation) {
            framesAfterEnd = 0
            if (speechSamples < minimumFinalSpeechSamples && !hasEmittedChunks) phrase = null
        }
        if (onStream != null) {
            val output = stream
            if (output == null) onNoSpeech() else output.close()
            stream = null
            sentFrames = 0
        } else if (onChunk != null) {
            val valid = speechSamples >= minimumFinalSpeechSamples || (hasEmittedChunks && speechSamples > 0)
            if (valid || hasEmittedChunks) {
                // A pause immediately after a duration boundary closes the sentence without
                // resending only overlap/silence to ASR.
                onChunk.invoke(VoiceAudioChunk(if (valid) currentWav() else null, chunkOverlapSamples, isFinal = true, phrase = phrase))
            } else onNoSpeech()
        } else if (speechSamples >= minimumFinalSpeechSamples && segment.isNotEmpty()) {
            onFinal(currentWav())
        } else {
            onNoSpeech()
        }
        if (continuous && autoStop) {
            finished = false
            segment.clear()
            activationWindow.clear()
            preRoll.clear()
            speechSamples = 0
            trailingSilenceFrames = 0
            framesSincePartial = 0
            hasEmittedChunks = false
            chunkOverlapSamples = 0
        } else if (autoStop) onAutoStop()
    }

    private fun currentWav(): ByteArray {
        val pcmSize = segment.sumOf(ByteArray::size)
        val pcm = ByteArray(pcmSize)
        var offset = 0
        segment.forEach { frame ->
            frame.copyInto(pcm, offset)
            offset += frame.size
        }
        return pcm16ToWav(pcm, sampleRate)
    }
}

private data class FrameMetrics(val rms: Double, val zeroCrossingRate: Double)

private fun frameMetrics(frame: ByteArray): FrameMetrics {
    val samples = frame.size / 2
    if (samples == 0) return FrameMetrics(0.0, 0.0)
    var squareSum = 0.0
    var sum = 0.0
    var crossings = 0
    var previous = 0
    repeat(samples) { index ->
        val offset = index * 2
        val value = ((frame[offset].toInt() and 0xff) or (frame[offset + 1].toInt() shl 8)).toShort().toInt()
        val normalized = value / 32768.0
        squareSum += normalized * normalized
        sum += normalized
        if (index > 0 && (value >= 0) != (previous >= 0)) crossings++
        previous = value
    }
    return FrameMetrics(
        // A DC offset can have a large RMS while being completely inaudible.
        rms = sqrt(max(0.0, squareSum / samples - (sum / samples) * (sum / samples))),
        zeroCrossingRate = crossings.toDouble() / max(1, samples - 1),
    )
}
