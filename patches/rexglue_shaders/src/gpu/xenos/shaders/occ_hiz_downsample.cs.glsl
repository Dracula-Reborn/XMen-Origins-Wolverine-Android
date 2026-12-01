#version 460
#extension GL_EXT_samplerless_texture_functions : require

layout(local_size_x = 8, local_size_y = 8, local_size_z = 1) in;

layout(set = 0, binding = 0) uniform texture2D src_depth;

layout(std430, set = 1, binding = 0) writeonly buffer HiZOut {
  float cells[];
} hiz_out;

layout(push_constant) uniform HiZConstants {
  uint vp_x;
  uint vp_y;
  uint vp_w;
  uint vp_h;
  uint dst_offset_floats;
  uint reversed_z;
};

void main() {
  uint ox = gl_GlobalInvocationID.x;
  uint oy = gl_GlobalInvocationID.y;
  if (ox >= 160u || oy >= 90u) {
    return;
  }
  uint x0 = vp_x + (ox * vp_w) / 160u;
  uint x1 = vp_x + ((ox + 1u) * vp_w + 159u) / 160u;
  uint y0 = vp_y + (oy * vp_h) / 90u;
  uint y1 = vp_y + ((oy + 1u) * vp_h + 89u) / 90u;
  if (x1 <= x0) x1 = x0 + 1u;
  if (y1 <= y0) y1 = y0 + 1u;
  ivec2 tex_sz = textureSize(src_depth, 0);
  int max_x = max(tex_sz.x - 1, 0);
  int max_y = max(tex_sz.y - 1, 0);
  float acc = (reversed_z != 0u) ? 1.0 : 0.0;
  for (uint y = y0; y < y1; ++y) {
    int cy = min(int(y), max_y);
    for (uint x = x0; x < x1; ++x) {
      int cx = min(int(x), max_x);
      float d = texelFetch(src_depth, ivec2(cx, cy), 0).r;
      acc = (reversed_z != 0u) ? min(acc, d) : max(acc, d);
    }
  }
  hiz_out.cells[dst_offset_floats + oy * 160u + ox] = acc;
}
