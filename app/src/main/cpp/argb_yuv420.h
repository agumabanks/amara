#pragma once
#include <cstddef>
#include <cstdint>
namespace amara {
struct YuvPlane { uint8_t* data; size_t capacity; int rowStride; int pixelStride; };
inline bool fits(YuvPlane p,int columns,int rows) {
    if(!p.data || columns<=0 || rows<=0 || p.pixelStride<=0 || p.rowStride<=0)return false;
    const uint64_t rowBytes=uint64_t(columns-1)*uint64_t(p.pixelStride)+1;
    const uint64_t required=uint64_t(rows-1)*uint64_t(p.rowStride)+rowBytes;
    return rowBytes<=uint64_t(p.rowStride) && required<=p.capacity;
}
inline bool validArgb420(size_t pixels,int w,int h,YuvPlane y,YuvPlane u,YuvPlane v) {
    return w>0 && h>0 && w<=4096 && h<=4096 && w%2==0 && h%2==0 &&
        uint64_t(w)*uint64_t(h)<=pixels && fits(y,w,h) && fits(u,w/2,h/2) && fits(v,w/2,h/2);
}
bool convertArgb420(const int32_t* pixels,size_t count,int w,int h,YuvPlane y,YuvPlane u,YuvPlane v);
}
