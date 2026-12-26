package co.sanaa.agent.actions

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import co.sanaa.agent.modules.ProductAdTemplate
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.*

/** Original non-verbal cues. The same PCM score feeds the native export and local film review. */
internal object ProductSound {
    const val RATE = 32000
    fun samples(style: ProductAdTemplate): ByteArray {
        val audio = FloatArray(15*RATE)
        val random = Random(2471L)
        val punch = style == ProductAdTemplate.KINETIC || style == ProductAdTemplate.SPORT
        val note = listOf(329.63,392.0,220.0,246.94,440.0,293.66,261.63,196.0)[style.ordinal]
        fun tone(time: Double, freq: Double, level: Double, decay: Double, drop: Double=0.0) {
            val start = (time*RATE).toInt()
            for(i in 0 until min((decay*5*RATE).toInt(),audio.size-start)) {
                val t = i.toDouble()/RATE
                val phase = 2*PI*(freq*t + drop*(1-exp(-t*29))/29)
                audio[start+i] += (level*min(1.0,t*185)*exp(-t/decay)*(sin(phase)+.17*sin(phase*2.002))).toFloat()
            }
        }
        fun glide(time: Double, length: Double) {
            val start = (time*RATE).toInt()
            val n = (length*RATE).toInt()
            var low = 0.0
            var bass = 0.0
            for(i in 0 until n) {
                val x = i.toDouble()/n
                low += (random.nextDouble()*2-1-low)*(.045+.26*x)
                bass += (low-bass)*.025
                audio[start+i] += ((low-bass)*sin(PI*x).pow(2)*if(punch).31 else .19).toFloat()
            }
        }
        glide(0.0,.62)
        tone(.24, note*.5,.16,.34)
        tone(.32, note*1.5,.075,.49)
        tone(2.0,note,.12,.43)
        tone(2.13,note*1.25,.072,.44)
        glide(4.79,.65)
        tone(5.2,note*2,.09,.16)
        glide(7.7,.58)
        tone(8.06,note*.75,.16,.33)
        if(punch) for(t in listOf(.11,1.98,2.48,4.98,6.48,7.99,8.49,10.99,12.99))
            tone(t,65.4,.29,.098,131.0)
        glide(10.68,.56)
        tone(11.13,note,.13,.35)
        tone(11.22,note*1.5,.12,.41)
        tone(12.98,note,.16,.32)
        tone(13.13,note*1.5,.12,.36)
        tone(13.27,note*2,.09,.4)
        return ByteBuffer.allocate(audio.size*2).order(ByteOrder.LITTLE_ENDIAN).apply {
            for(sample in audio) putShort((sample.coerceIn(-1f,1f)*32767).toInt().toShort())
        }.array()
    }

    private data class Packet(val bytes: ByteArray, val time: Long, val flags: Int)
    class Track(val format: MediaFormat, val write: (MediaMuxer, Int, Long) -> Unit)

    /** Encode before starting the muxer so audio and AVC formats are both known at start. */
    fun encode(style: ProductAdTemplate, active: () -> Unit): Track {
        val pcm = samples(style)
        val format = MediaFormat.createAudioFormat("audio/mp4a-latm",RATE,1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE,96000)
        }
        val packets = mutableListOf<Packet>()
        val codec = MediaCodec.createEncoderByType("audio/mp4a-latm")
        try {
            codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val deadline = SystemClock.elapsedRealtime()+15000L
            val info = MediaCodec.BufferInfo()
            var queued = 0
            var done = false
            while(true) {
                active()
                check(SystemClock.elapsedRealtime()<deadline) { "Sound encoding timed out" }
                if(!done) {
                    val slot = codec.dequeueInputBuffer(5000)
                    if(slot>=0) {
                        val input = requireNotNull(codec.getInputBuffer(slot)).apply { clear() }
                        val n = minOf(pcm.size-queued,input.remaining(),2048) and -2
                        done = queued==pcm.size
                        if(!done) input.put(pcm,queued,n)
                        codec.queueInputBuffer(slot,0,n,queued*500000L/RATE,if(done) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        queued+=n
                    }
                }
                val out = codec.dequeueOutputBuffer(info,if(done) 5000 else 0)
                if(out<0) continue
                if(info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0 && info.presentationTimeUs in 0 until 15_000_000L) {
                    val buffer = requireNotNull(codec.getOutputBuffer(out))
                    buffer.position(info.offset)
                    val bytes = ByteArray(info.size)
                    buffer.get(bytes)
                    packets.add(Packet(bytes,info.presentationTimeUs,info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()))
                }
                codec.releaseOutputBuffer(out,false)
                if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0) break
            }
            check(packets.isNotEmpty() && packets.last().time>14_850_000) { "Incomplete sound export" }
            var cursor = 0
            return Track(codec.outputFormat) { muxer, index, until ->
                while(cursor<packets.size && packets[cursor].time<=until) {
                    val packet = packets[cursor++]
                    info.set(0,packet.bytes.size,packet.time,packet.flags)
                    muxer.writeSampleData(index,ByteBuffer.wrap(packet.bytes),info)
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
    }
}
