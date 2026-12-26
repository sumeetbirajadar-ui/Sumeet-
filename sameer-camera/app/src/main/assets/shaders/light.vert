#version 300 es
in vec4 aFramePosition;
out vec2 vTex;             // position in the finished picture, y up
void main() {
  gl_Position = aFramePosition;
  vTex = aFramePosition.xy * 0.5 + 0.5;
}
