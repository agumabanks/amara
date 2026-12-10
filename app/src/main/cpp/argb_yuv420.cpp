#include "argb_yuv420.h"
namespace amara {
static uint8_t byte(int v) { return static_cast<uint8_t>(v<0?0:v>255?255:v); }
bool convertArgb420(const int32_t* pixels,size_t count,int w,int h,YuvPlane y,YuvPlane u,YuvPlane v) {
    // Validate ALL planes before the first write, including a truncated final row.
    if(!pixels || !validArgb420(count,w,h,y,u,v))return false;
    for(int row=0;row<h;++row) {
        auto* yr=y.data+size_t(row)*y.rowStride;
        for(int col=0;col<w;++col) {
            const uint32_t rgb=static_cast<uint32_t>(pixels[size_t(row)*w+col]);
            const int r=(rgb>>16)&255,g=(rgb>>8)&255,b=rgb&255;
            yr[size_t(col)*y.pixelStride]=byte(((66*r+129*g+25*b+128)>>8)+16);
            if((row&1)==0 && (col&1)==0) {
                u.data[size_t(row/2)*u.rowStride+size_t(col/2)*u.pixelStride]=byte(((-38*r-74*g+112*b+128)>>8)+128);
                v.data[size_t(row/2)*v.rowStride+size_t(col/2)*v.pixelStride]=byte(((112*r-94*g-18*b+128)>>8)+128);
            }
        }
    }
    return true;
}
}
