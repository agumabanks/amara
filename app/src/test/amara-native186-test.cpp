#include "argb_yuv420.h"
#include <array>
#include <cassert>
#include <iostream>
#include <vector>
using amara::YuvPlane;
int main() {
 int tests=0;
 // Established limited-range BT.601 primary samples, independent of row implementation.
 for(const auto& sample:std::vector<std::array<uint32_t,4>>{{0xff000000,16,128,128},{0xffffffff,235,128,128},{0xffff0000,82,90,240},{0xff00ff00,144,54,34},{0xff0000ff,41,240,110}}) {
  std::vector<int32_t> pixels(4,static_cast<int32_t>(sample[0]));std::vector<uint8_t> y(4),u(1),v(1);
  assert(amara::convertArgb420(pixels.data(),4,2,2,{y.data(),4,2,1},{u.data(),1,1,1},{v.data(),1,1,1}));
  for(auto value:y)assert(value==sample[1]);assert(u[0]==sample[2] && v[0]==sample[3]);
 }tests++;
 { // Overlapping NV12 chroma views; preserve padding and last-row unmapped bytes.
  std::vector<int32_t> pixels{int32_t(0xffff0000),0, int32_t(0xff0000ff),0, 0,0,0,0};
  std::vector<uint8_t> y(10,77),uv(4,77);
  assert(amara::convertArgb420(pixels.data(),8,4,2,{y.data(),10,6,1},{uv.data(),3,4,2},{uv.data()+1,3,4,2}));
  assert((uv==std::vector<uint8_t>{90,240,240,110}));assert(y[4]==77 && y[5]==77);
 }tests++;
 { // Padded separate planes and non-unit luma pixel stride.
  std::vector<int32_t> pixels(16,int32_t(0xffffffff));std::vector<uint8_t> y(31,77),u(7,77),v(7,77);
  assert(amara::convertArgb420(pixels.data(),16,4,4,{y.data(),31,8,2},{u.data(),7,4,2},{v.data(),7,4,2}));
  for(int r=0;r<4;r++)for(int c=0;c<4;c++)assert(y[r*8+c*2]==235);
  assert(y[1]==77 && y[7]==77 && u[1]==77 && u[3]==77 && v[1]==77);
 }tests++;
 { // Validation is atomic: no plane changes for ANY incomplete input/plane/layout.
  std::vector<int32_t> pixels(16,int32_t(0xffff0000));std::vector<uint8_t> y(16,77),u(4,77),v(4,77);
  auto check=[&](size_t count,int w,int h,YuvPlane yy,YuvPlane uu,YuvPlane vv) {
   assert(!amara::convertArgb420(pixels.data(),count,w,h,yy,uu,vv));
   for(auto* plane:{&y,&u,&v})for(auto b:*plane)assert(b==77);
  };
  YuvPlane yy{y.data(),16,4,1},uu{u.data(),4,2,1},vv{v.data(),4,2,1};
  check(15,4,4,yy,uu,vv);check(16,3,4,yy,uu,vv);check(16,4,-4,yy,uu,vv);
  check(16,4,4,yy,uu,{v.data(),3,2,1});check(16,4,4,{y.data(),16,1,1},uu,vv);
  check(16,4,4,yy,{u.data(),4,2,0},vv);check(16,4,4,yy,uu,{nullptr,4,2,1});
 }tests++;
 { // Actual portrait frame dimensions exercise full output ranges under sanitizers.
  int w=720,h=1280;std::vector<int32_t> pixels(w*h,int32_t(0xff00ff00));
  std::vector<uint8_t> y(w*h),u(w*h/4),v(w*h/4);
  assert(amara::convertArgb420(pixels.data(),pixels.size(),w,h,{y.data(),y.size(),w,1},{u.data(),u.size(),w/2,1},{v.data(),v.size(),w/2,1}));
  assert(y.front()==144 && y.back()==144 && u.back()==54 && v.back()==34);
 }tests++;
 std::cout<<"{\"native_regression_groups\":"<<tests<<",\"failed\":0,\"sanitizers\":\"address,undefined\"}\n";
}
