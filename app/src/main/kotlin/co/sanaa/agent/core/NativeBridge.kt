package co.sanaa.agent.core

object NativeBridge {
    init { System.loadLibrary("sanaa_agent") }
    external fun convertArgb420(pixels:IntArray,width:Int,height:Int,
        y:java.nio.ByteBuffer,yLimit:Int,yRow:Int,yPixel:Int,
        u:java.nio.ByteBuffer,uLimit:Int,uRow:Int,uPixel:Int,
        v:java.nio.ByteBuffer,vLimit:Int,vRow:Int,vPixel:Int):Boolean
    external fun parseMessage(rawTree: String): String
    external fun nextScheduledDelay(nowEpochMs: Long, targetEpochMs: Long): Long
}
