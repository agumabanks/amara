package co.sanaa.agent.actions

import android.graphics.*
import android.media.*
import co.sanaa.agent.modules.AmaraAdSpec
import java.io.File

/** Hardware AVC encoding with bounded duration, timeout and memory; works without a server renderer. */
object AmaraVideoEncoder {
    // Portrait 720p at 24 fps gives type and gentle motion a clean mobile-feed finish.
    internal const val WIDTH = 720
    internal const val HEIGHT = 1280
    internal const val FPS = 24
    fun render(output: File, ad: AmaraAdSpec, encodedPhotos: List<ByteArray>, ensureActive: () -> Unit = {}) {
        renderFrames(output,ad,encodedPhotos,ensureActive,true)
    }
    internal fun renderPreview(output:File,ad:AmaraAdSpec,encodedPhotos:List<ByteArray>,ensureActive:()->Unit={}) {
        renderFrames(output,ad,encodedPhotos,ensureActive,false)
    }
    private fun renderFrames(output:File,ad:AmaraAdSpec,encodedPhotos:List<ByteArray>,ensureActive:()->Unit,reportProgress:Boolean) {
        ensureActive()
        val full=co.sanaa.agent.modules.ProductAdTemplate.fullGallery(ad)
        require(encodedPhotos.isNotEmpty() && (full || encodedPhotos.size<=4))
        val photos=mutableListOf<Bitmap>()
        var codec: MediaCodec?=null;var muxer: MediaMuxer?=null;var started=false;var complete=false;var finished=false
        val frame=Bitmap.createBitmap(WIDTH,HEIGHT,Bitmap.Config.ARGB_8888)
        try {
            if (full) photos+=StudioGallery.decode(encodedPhotos,ensureActive)
            else encodedPhotos.forEach { bytes ->
                ensureActive()
                val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
                require(opts.outWidth>0 && opts.outHeight>0)
                opts.inSampleSize=1
                while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>1440) opts.inSampleSize*=2
                opts.inJustDecodeBounds=false
                photos+=requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts))
            }
            val scene=AmaraMotionScene(ad,photos);val canvas=Canvas(frame)
            canvas.scale(WIDTH/AmaraMotionScene.WIDTH.toFloat(),HEIGHT/AmaraMotionScene.HEIGHT.toFloat())
            val width=frame.width;val height=frame.height
            val format=MediaFormat.createVideoFormat("video/avc",width,height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE,4_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE,FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1)
            }
            val duration=AmaraMotionScene.durationSeconds(ad)
            val soundtrack = co.sanaa.agent.modules.ProductAdTemplate.current(ad)
                ?.takeUnless { ad.studio?.has(co.sanaa.agent.modules.SeasonalDeal.KEY)==true }?.let {
                ProductSound.encode(it,ensureActive,duration,scene.gallerySize)
            }
            var audioTrack = -1
            val encoder=MediaCodec.createEncoderByType("video/avc");codec=encoder
            encoder.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);encoder.start()
            val writer=MediaMuxer(output.absolutePath,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);muxer=writer
            val info=MediaCodec.BufferInfo();var track=-1;var inputDone=false;var index=0
            val total=duration*FPS
            val pixels=IntArray(width*height)
            val deadline=android.os.SystemClock.elapsedRealtime()+180_000L
            var samples=0
            fun checkDeadline() {
                check(android.os.SystemClock.elapsedRealtime()<deadline) {
                    "Ad video encoding timed out (codec=${encoder.name}; input=$index/$total; samples=$samples; eosQueued=$inputDone; muxerStarted=$started)"
                }
            }
            while(!complete) {
                ensureActive()
                checkDeadline()
                if(!inputDone) {
                    val slot=encoder.dequeueInputBuffer(10_000)
                    if(slot>=0) {
                        if(index==total) {
                            encoder.queueInputBuffer(slot,0,0,index*1_000_000L/FPS,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true
                        } else {
                            scene.draw(canvas,index.toFloat()/FPS)
                            frame.getPixels(pixels,0,width,0,0,width,height)
                            val input=requireNotNull(encoder.getInputImage(slot)) { "Encoder has no flexible YUV input" }
                            try { fillYuv(input,pixels,width,height) } finally { input.close() }
                            encoder.queueInputBuffer(slot,0,width*height*3/2,index*1_000_000L/FPS,0)
                            index++
                            if (reportProgress && index % FPS == 0) co.sanaa.agent.core.RuntimeStatusBus.queueActivity("Preparing artwork: ${index/FPS}/${duration} seconds")
                        }
                    }
                }
                var out=encoder.dequeueOutputBuffer(info,10_000)
                while(out!=MediaCodec.INFO_TRY_AGAIN_LATER) {
                    ensureActive()
                    checkDeadline()
                    if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        check(!started)
                        track=writer.addTrack(encoder.outputFormat)
                        if (soundtrack!=null) audioTrack=writer.addTrack(soundtrack.format)
                        writer.start()
                        started=true
                    } else if(out>=0) {
                        val bytes=requireNotNull(encoder.getOutputBuffer(out))
                        if(info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0 && info.size>0) {
                            check(started);bytes.position(info.offset);bytes.limit(info.offset+info.size)
                            soundtrack?.write?.invoke(writer,audioTrack,info.presentationTimeUs)
                            writer.writeSampleData(track,bytes,info);samples++
                        }
                        complete=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                        encoder.releaseOutputBuffer(out,false)
                    }
                    if(complete) break
                    out=encoder.dequeueOutputBuffer(info,0)
                }
            }
            check(samples>0 && started)
            soundtrack?.write?.invoke(writer,audioTrack,Long.MAX_VALUE)
            writer.stop();started=false
            check(output.length() in 1..40L*1024*1024) { "Ad video size invalid" }
            finished=true
        } finally {
            runCatching { codec?.stop() };codec?.release()
            if(started) runCatching { muxer?.stop() };muxer?.release()
            frame.recycle();photos.forEach(Bitmap::recycle)
            if(!finished) output.delete()
        }
    }
    private fun fillYuv(image: Image, pixels: IntArray, width: Int, height: Int) {
        require(image.format==ImageFormat.YUV_420_888 && image.planes.size==3)
        val y=image.planes[0];val u=image.planes[1];val v=image.planes[2]
        val yb=y.buffer;val ub=u.buffer;val vb=v.buffer
        // Native conversion preserves the existing coefficients and sample positions.
        // Plane limits/strides are checked before any write; padding is untouched.
        check(co.sanaa.agent.core.NativeBridge.convertArgb420(pixels,width,height,
            yb,yb.limit(),y.rowStride,y.pixelStride,ub,ub.limit(),u.rowStride,u.pixelStride,
            vb,vb.limit(),v.rowStride,v.pixelStride)) { "Encoder YUV plane layout is invalid" }
    }
}
