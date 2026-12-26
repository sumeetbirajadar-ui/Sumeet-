#version 300 es
precision highp float;
uniform sampler2D uTexSampler;
uniform float uFlip;       // 1 when this output is not mirrored but the preview is
uniform float uTurn;       // quarter turns between this output and upright, as in Turn.kt
uniform float uAspect;     // picture width / height
uniform vec3 uFace;        // centre x, centre y, height
uniform vec3 uAmbient, uKey, uLeft, uRight;
uniform vec3 uPool;        // radius, dx, dy in face heights
uniform float uGobo, uSaturation, uFlicker, uTime, uStrength;
uniform vec3 uLookShadow, uLookHigh;
uniform vec4 uLookTone;    // contrast, lift, gain, gamma
uniform mat4 uTexMatrix;
uniform vec3 uHorizon;     // cos, sin, zoom
uniform float uEffect;     // 0 = none, otherwise position in Effects.kt + 1
uniform vec4 uTone;        // exposure, contrast, highlights, shadows
uniform vec4 uColor;       // warmth, tint, vibrance, saturation
uniform vec4 uFinish;      // clarity, dehaze, vignette, grain
uniform float uSkin;
in vec2 vTex;
out vec4 outColor;

bool is(float n) { return abs(uEffect - n) < 0.5; }

// Positions called "p" are in the upright picture, 0..1 with y down, whichever way the phone is held.
vec2 upright(vec2 t) {
  vec2 p = vec2(mix(t.x, 1.0 - t.x, uFlip), 1.0 - t.y);
  if (uTurn > 2.5) return vec2(1.0 - p.y, p.x);
  if (uTurn > 1.5) return 1.0 - p;
  if (uTurn > 0.5) return vec2(p.y, 1.0 - p.x);
  return p;
}
vec3 cam(vec2 p) {
  p = clamp(p, 0.0, 1.0);
  if (uTurn > 2.5) p = vec2(p.y, 1.0 - p.x);
  else if (uTurn > 1.5) p = 1.0 - p;
  else if (uTurn > 0.5) p = vec2(1.0 - p.y, p.x);
  vec2 t = vec2(mix(p.x, 1.0 - p.x, uFlip), 1.0 - p.y);
  t = (t - 0.5) / uHorizon.z;
  t.x *= uAspect;
  t = vec2(uHorizon.x * t.x + uHorizon.y * t.y, -uHorizon.y * t.x + uHorizon.x * t.y);
  t.x /= uAspect;
  return clamp(texture(uTexSampler, (uTexMatrix * vec4(t + 0.5, 0.0, 1.0)).xy).rgb, 0.0, 1.0);
}
float bright(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float noise(vec2 p) {
  vec2 i = floor(p), f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}

float gobo(vec2 q) {           // q: distance from face in face heights
  if (uGobo < 0.5) return 1.0;
  if (uGobo < 1.5) {           // slats, tilted slightly
    float s = abs(fract((q.y + q.x * 0.14) * 1.9) - 0.5) * 2.0;
    return smoothstep(0.32, 0.56, s);
  }
  if (uGobo < 2.5) {           // leaves moving in a light wind
    vec2 w = q * 2.3 + vec2(sin(uTime * 0.5) * 0.12, cos(uTime * 0.37) * 0.08);
    float n = noise(w) * 0.65 + noise(w * 2.3 + 7.0) * 0.35;
    return smoothstep(0.42, 0.6, n);
  }
  // A beam widening down from the upper left, brightest on the face.
  vec2 dir = normalize(vec2(0.75, 0.66));
  vec2 o = q + dir * 3.2;
  float along = dot(o, dir), across = abs(dot(o, vec2(-dir.y, dir.x)));
  return along <= 0.0 ? 0.0 : 1.0 - smoothstep(along * 0.2, along * 0.34, across);
}

vec2 disc(int i) { float a = float(i) * 2.39996; return vec2(cos(a), sin(a)) * sqrt((float(i) + 0.5) / 12.0); }

vec3 blurred(vec2 p, vec2 r) {
  vec3 sum = vec3(0.0);
  for (int i = 0; i < 12; i++) sum += cam(p + disc(i) * r);
  return sum / 12.0;
}

// Averages only with pixels of similar brightness, so eyes, brows and hair keep their edges.
vec3 smoothSkin(vec3 c, vec2 p, vec2 q, vec2 unit) {
  float near = 1.0 - smoothstep(0.75, 1.15, length(q * vec2(1.25, 0.9)));
  float cr = c.r - c.g, cb = c.g - c.b;
  float tone = smoothstep(0.015, 0.07, cr) * (1.0 - smoothstep(0.42, 0.6, cr)) * smoothstep(-0.05, 0.02, cb);
  float k = uSkin * near * tone;
  if (k < 0.01) return c;
  vec3 sum = c; float n = 1.0, y = bright(c);
  for (int i = 0; i < 12; i++) {
    vec3 s = cam(p + disc(i) * unit * uFace.z * 0.035);
    float w = exp(-pow((bright(s) - y) / 0.07, 2.0));
    sum += s * w; n += w;
  }
  return mix(c, sum / n, k * 0.75);
}

void main() {
  vec2 p = upright(vTex);
  float aspect = uAspect;
  if (uTurn > 2.5 || (uTurn > 0.5 && uTurn < 1.5)) aspect = 1.0 / aspect;
  vec2 screen = p;                               // before any bending
  vec2 unit = vec2(1.0 / aspect, 1.0);           // a step of equal length in both directions
  float tick = floor(uTime * 12.0);

  if (is(10.0)) p.x = p.x < 0.5 ? p.x : 1.0 - p.x;
  if (is(11.0)) {
    vec2 d = (p - 0.5) / unit; float a = atan(d.y, d.x), w = 1.0471976;
    a = abs(mod(a, w) - w * 0.5);
    p = 0.5 + vec2(cos(a), sin(a)) * length(d) * unit;
  }
  if (is(13.0)) { vec2 cell = unit / 54.0; p = (floor(p / cell) + 0.5) * cell; }
  if (is(7.0)) p.x += (noise(vec2(p.y * 90.0, tick)) - 0.5) * 0.006 + smoothstep(0.96, 1.0, p.y) * 0.05 * sin(p.y * 300.0 + uTime * 20.0);
  float jump = step(0.72, hash(vec2(tick, 5.0)));
  if (is(8.0)) { float band = floor(p.y * 18.0); p.x += jump * step(0.7, hash(vec2(band, tick))) * (hash(vec2(tick, band)) - 0.5) * 0.16; }
  if (is(6.0)) p.y += (hash(vec2(tick, 2.0)) - 0.5) * 0.004;

  vec3 v = cam(p);
  vec2 q = vec2((p.x - uFace.x) * aspect, p.y - uFace.y) / uFace.z;
  if (uSkin > 0.01) v = smoothSkin(v, p, q, unit);

  if (is(7.0) || is(8.0)) { float d = is(7.0) ? 0.004 : 0.003 + 0.012 * jump; v.r = cam(p + vec2(d, 0.0)).r; v.b = cam(p - vec2(d, 0.0)).b; }
  if (is(9.0)) { vec2 d = (p - 0.5) * 0.016; v = vec3(cam(p - d).r, v.g, cam(p + d).b); v = mix(v, (cam(p + d * 8.0) + cam(p - d * 8.0)) * 0.5, 0.22 * smoothstep(0.15, 0.6, length(p - 0.5))); }
  if (is(12.0)) { float k = smoothstep(0.12, 0.42, abs(p.y - uFace.y - uFace.z * 0.3)); if (k > 0.01) v = mix(v, blurred(p, unit * 0.016 * k), k); }
  if (is(3.0)) { vec3 b = blurred(p, unit * 0.035); v = mix(v, 1.0 - (1.0 - v) * (1.0 - b * b), 0.55); }

  // Adjustments, on linear light where that matters.
  if (abs(uFinish.x) > 0.01) v += (bright(v) - bright(blurred(p, unit * 0.014))) * uFinish.x * 1.1 * (1.0 - pow(abs(2.0 * bright(v) - 1.0), 3.0));
  v = clamp(v, 0.0, 1.0);
  vec3 lin = pow(v, vec3(2.2));
  lin *= exp2(uTone.x * 1.5) * vec3(exp2(uColor.x * 0.45), exp2(-uColor.y * 0.3), exp2(-uColor.x * 0.45));
  // Brightening rolls off towards white instead of clipping.
  if (uTone.x > 0.001) { vec3 o = max(lin - 0.7, 0.0); lin = min(lin, 0.7) + 0.3 * (1.0 - exp(-o / 0.3)); }
  vec2 k = (q - uPool.yz) * vec2(1.15, 0.9);
  float pool = exp(-dot(k, k) / (uPool.x * uPool.x) * 1.4);
  float g = gobo(q);

  float flick = 1.0 + uFlicker * (noise(vec2(uTime * 7.0, 3.0)) - 0.5) * 2.0;
  // The beam replaces the pool; other patterns cut shapes out of it, with some light leaking through.
  float lit = uGobo > 2.5 ? max(g, pool * 0.35) : pool * mix(0.12, 1.0, g);
  vec3 light = mix(uAmbient, uKey, lit) * flick;
  light *= mix(uLeft, uRight, smoothstep(-1.1, 1.1, q.x));

  float y = dot(lin, vec3(0.2126, 0.7152, 0.0722));
  vec3 c = mix(vec3(y), lin, uSaturation) * light;
  c = mix(lin, c, uStrength);
  // Roll highlights off softly instead of clipping them.
  vec3 over = max(c - 0.7, 0.0);
  c = min(c, 0.7) + 0.3 * (1.0 - exp(-over / 0.3));
  c = mix(lin, c, step(0.001, uStrength));

  v = pow(max(c, 0.0), vec3(1.0 / 2.2));
  float l = clamp(bright(v), 0.0, 1.0);
  float shape = uTone.w * 0.55 * l * pow(1.0 - l, 3.0) * 2.4 + uTone.z * 0.5 * l * l * l * (1.0 - l) * 2.4 - uTone.y * 0.09 * sin(6.2831853 * l);
  v *= max(l + shape, 0.0) / max(l, 0.004);
  if (uFinish.y > 0.01) { float veil = uFinish.y * 0.16; v = max(v - veil, 0.0) / (1.0 - veil); v = mix(vec3(bright(v)), v, 1.0 + uFinish.y * 0.25); }
  float sat = max(v.r, max(v.g, v.b)) - min(v.r, min(v.g, v.b));
  v = mix(vec3(bright(v)), v, max(0.0, 1.0 + uColor.w + uColor.z * (1.0 - sat) * 0.9));
  v = clamp(v, 0.0, 1.0);
  vec3 s = -sin(6.2831853 * v);
  vec3 sh = (1.0 - v) * (1.0 - v) * v * 4.0;
  vec3 hi = v * v * (1.0 - v) * 4.0;
  v = uLookTone.y + uLookTone.z * pow(v, vec3(uLookTone.w)) + uLookTone.x * s + uLookShadow * sh + uLookHigh * hi;
  v = clamp(v, 0.0, 1.0);

  float y2 = bright(v), grain = uFinish.w * 0.13, edge = uFinish.z;
  if (is(1.0)) v = vec3(smoothstep(0.02, 0.98, y2));
  if (is(2.0)) { v = mix(vec3(y2), v, 0.72) * 0.84 + vec3(0.085, 0.075, 0.09); grain = max(grain, 0.05); }
  if (is(4.0)) {
    vec2 a = (screen - vec2(1.05, 0.25 + 0.1 * sin(uTime * 0.6))) / unit, b = (screen - vec2(-0.05, 0.85 + 0.08 * cos(uTime * 0.5))) / unit;
    vec3 leak = vec3(1.0, 0.42, 0.12) * exp(-dot(a, a) * 9.0) + vec3(1.0, 0.2, 0.35) * exp(-dot(b, b) * 11.0) * 0.8;
    v = 1.0 - (1.0 - v) * (1.0 - leak * (0.65 + 0.12 * sin(uTime)));
  }
  if (is(5.0)) { float skin = smoothstep(0.02, 0.15, v.r - v.b); v += mix(vec3(-0.05, 0.015, 0.05) * (1.0 - y2), vec3(0.05, 0.012, -0.045), skin) * smoothstep(0.0, 0.2, y2); }
  if (is(6.0)) {
    v = vec3(y2) * vec3(1.05, 0.94, 0.76) * (0.93 + 0.07 * hash(vec2(tick, 9.0))) + 0.02;
    float line = hash(vec2(floor(uTime * 5.0), 3.0));
    v += 0.22 * (1.0 - smoothstep(0.0, 0.0014, abs(screen.x - line))) * step(0.5, hash(vec2(floor(uTime * 5.0), 4.0)));
    grain = max(grain, 0.1); edge = max(edge, 0.7);
  }
  if (is(7.0)) { v = mix(vec3(y2), v, 0.8) * (0.95 + 0.05 * sin(screen.y * 1400.0)) + 0.03; grain = max(grain, 0.06); }
  if (edge > 0.01) { vec2 d = (screen - 0.5) * 1.25; v *= 1.0 - edge * smoothstep(0.18, 1.0, dot(d, d) * 1.6); }
  if (grain > 0.001) v += (hash(floor(screen / unit * 900.0) + mod(floor(uTime * 24.0), 60.0) * 1.7) - 0.5) * grain * (1.0 - abs(2.0 * y2 - 1.0) * 0.6);
  // 2.39:1 on a sideways picture; a gentler crop on an upright one.
  if (is(14.0)) { float keep = aspect > 1.0 ? min(1.0, aspect / 2.39) : 0.78; v *= step(abs(screen.y - 0.5), keep * 0.5); }
  outColor = vec4(clamp(v, 0.0, 1.0), 1.0);
}
