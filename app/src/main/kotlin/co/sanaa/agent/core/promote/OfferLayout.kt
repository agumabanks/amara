package co.sanaa.agent.core.promote

/** Shared logical pixels: rendering never stretches a portrait design to another ratio. */
data class OfferBox(val x:Int,val y:Int,val w:Int,val h:Int)
data class OfferLayout(val width:Int,val height:Int,val hero:OfferBox,val copy:OfferBox,val footer:OfferBox?=null) {
    companion object {
        fun create(aspect:String,family:Int):OfferLayout {
            require(family in 0..4)
            fun b(x:Int,y:Int,w:Int,h:Int)=OfferBox(x,y,w,h)
            return when(aspect) {
                "portrait" -> when(family) {
                    0->OfferLayout(720,1280,b(48,180,328,640),b(416,224,256,608))
                    1->OfferLayout(720,1280,b(32,32,656,520),b(48,600,624,232))
                    2->OfferLayout(720,1280,b(384,40,336,1200),b(48,240,296,552))
                    3->OfferLayout(720,1280,b(32,48,656,504),b(48,592,624,232))
                    else->OfferLayout(720,1280,b(32,540,656,708),b(48,192,624,248),b(48,468,624,48))
                }
                "feed" -> when(family) {
                    0->OfferLayout(720,900,b(0,0,720,500),b(40,532,640,308))
                    1->OfferLayout(720,900,b(32,32,656,448),b(40,520,640,320))
                    2->OfferLayout(720,900,b(0,352,720,488),b(40,52,640,260))
                    3->OfferLayout(720,900,b(32,48,656,460),b(40,542,640,298))
                    else->OfferLayout(720,900,b(32,270,656,400),b(40,40,640,200),b(40,710,640,130))
                }
                "square" -> when(family) {
                    0->OfferLayout(720,720,b(0,0,720,388),b(40,422,640,250))
                    1->OfferLayout(720,720,b(32,32,656,360),b(40,420,640,252))
                    2->OfferLayout(720,720,b(360,0,360,720),b(40,56,280,608))
                    3->OfferLayout(720,720,b(32,32,656,380),b(40,438,640,234))
                    else->OfferLayout(720,720,b(32,240,656,320),b(40,36,640,178),b(40,590,640,92))
                }
                "landscape" -> if(family==3) OfferLayout(960,540,b(24,24,480,440),b(552,40,376,460))
                    else if(family==4) OfferLayout(960,540,b(32,32,480,476),b(552,40,376,460))
                    else if(family==2) OfferLayout(960,540,b(504,0,456,540),b(40,40,424,460))
                    else OfferLayout(960,540,b(if(family==1)24 else 0,if(family==1)24 else 0,
                        if(family==1)504 else 528,if(family==1)492 else 540),b(576,40,344,460))
                else -> error("Choose portrait, feed, square or landscape.")
            }
        }
    }
}
