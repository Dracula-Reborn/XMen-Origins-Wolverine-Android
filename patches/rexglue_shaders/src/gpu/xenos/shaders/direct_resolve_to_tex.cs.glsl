#version 460
#extension GL_EXT_samplerless_texture_functions : require

layout(local_size_x = 8, local_size_y = 8, local_size_z = 1) in;

layout(set = 0, binding = 0) uniform texture2D src_rt;

#if defined(DST_FORMAT_RGBA16F)
layout(set = 0, binding = 1, rgba16f) uniform writeonly image2D dst_tex;
#elif defined(DST_FORMAT_RGBA8)
layout(set = 0, binding = 1, rgba8) uniform writeonly image2D dst_tex;
#elif defined(DST_FORMAT_R32F)
layout(set = 0, binding = 1, r32f) uniform writeonly image2D dst_tex;
#elif defined(DST_FORMAT_RGB10A2)
layout(set = 0, binding = 1, rgb10_a2) uniform writeonly image2D dst_tex;
#else
#error "Must define DST_FORMAT_RGBA16F, DST_FORMAT_RGBA8, DST_FORMAT_R32F, or DST_FORMAT_RGB10A2"
#endif

uint Float32To7e3(float v) {
  v = isnan(v) ? 0.0 : clamp(v, 0.0, 31.875);
  uint u = floatBitsToUint(v);
  uint den = bitfieldInsert(u, 1u, 23, 9) >> min(125u - (u >> 23), 24u);
  uint nor = u - (124u << 23);
  uint b = (u < 0x3E800000u) ? den : nor;
  return bitfieldExtract(b + 0x7FFFu + bitfieldExtract(b, 16, 1), 16, 10);
}

float Float7e3To32(uint f10) {
  uint e = bitfieldExtract(f10, 7, 3);
  uint m = bitfieldExtract(f10, 0, 7);
  if (e == 0u) {
    return float(m) * (1.0 / 512.0);
  }
  return ldexp(float(128u + m), int(e) - 10);
}

layout(push_constant) uniform DirectResolveConstants {
  uint src_x;
  uint src_y;
  uint dst_x;
  uint dst_y;
  uint width;
  uint height;
  uint flags;      // bit0: swap R<->B, bit1: 2_10_10_10_FLOAT clamp/quantize, bit2: D24FS8 * 2.0, bit3: 2_10_10_10->7e3, bit4: 7e3->2_10_10_10
  float exp_scale; // ldexp(1.0, copy_dest_exp_bias)
};

void main() {
  uint gx = gl_GlobalInvocationID.x;
  uint gy = gl_GlobalInvocationID.y;
  if (gx >= width || gy >= height) {
    return;
  }

  ivec2 src_size = textureSize(src_rt, 0);
  ivec2 src_coord = ivec2(
      min(int(src_x + gx), max(src_size.x - 1, 0)),
      min(int(src_y + gy), max(src_size.y - 1, 0)));
  vec4 c = texelFetch(src_rt, src_coord, 0);

#if defined(DST_FORMAT_R32F)
  if ((flags & 4u) != 0u) {
    c.r *= 2.0;
  }
  imageStore(dst_tex, ivec2(dst_x + gx, dst_y + gy), vec4(c.r, 0.0, 0.0, 0.0));
#else
  if ((flags & 16u) != 0u) {
    c.r = float(Float32To7e3(c.r)) * (1.0 / 1023.0);
    c.g = float(Float32To7e3(c.g)) * (1.0 / 1023.0);
    c.b = float(Float32To7e3(c.b)) * (1.0 / 1023.0);
    c.a = isnan(c.a) ? 0.0 : clamp(c.a, 0.0, 1.0);
    if ((flags & 1u) != 0u) {
      c = c.bgra;
    }
  } else {
    if ((flags & 8u) != 0u) {
      uvec3 u10 = uvec3(round(clamp(c.rgb, vec3(0.0), vec3(1.0)) * 1023.0));
      c.r = Float7e3To32(u10.r);
      c.g = Float7e3To32(u10.g);
      c.b = Float7e3To32(u10.b);
    } else if ((flags & 2u) != 0u) {
      c = mix(c, vec4(0.0), isnan(c));
      c.rgb = clamp(c.rgb, vec3(0.0), vec3(31.875));
      c.a = floor(clamp(c.a, 0.0, 1.0) * 3.0 + 0.5) / 3.0;
    }
    c *= exp_scale;
    if ((flags & 1u) != 0u) {
      c = c.bgra;
    }
  }
  imageStore(dst_tex, ivec2(dst_x + gx, dst_y + gy), c);
#endif
}
