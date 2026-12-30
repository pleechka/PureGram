//# common
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 v;
uniform sampler2D s;
uniform vec2 frame;
uniform float u;
uniform float clock;
const float PI = 3.14159265;
const vec3 LUM = vec3(0.2126, 0.7152, 0.0722);
vec3 lin(vec3 c) { return mix(c / 12.92, pow((max(c, 0.0) + 0.055) / 1.055, vec3(2.4)), step(0.04045, c)); }
vec3 gam(vec3 c) { c = max(c, 0.0); return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c)); }
vec4 at(vec2 p) { return texture2D(s, clamp(p / frame, 0.0, 1.0)); }
float luma(vec3 c) { return dot(c, LUM); }
float hash(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
vec2 hash2(vec2 p) { return vec2(hash(p), hash(p + 71.7)); }
float noise(vec2 p) { vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y); }
vec2 rot(vec2 p, float a) { float c = cos(a), d = sin(a); return vec2(c * p.x - d * p.y, d * p.x + c * p.y); }
vec3 screen(vec3 a, vec3 b) { return 1.0 - (1.0 - clamp(a, 0.0, 1.0)) * (1.0 - clamp(b, 0.0, 1.0)); }
vec3 overlay(vec3 a, vec3 b) { return mix(2.0 * a * b, 1.0 - 2.0 * (1.0 - a) * (1.0 - b), step(0.5, a)); }
vec2 bump(vec2 p, vec2 c, float r, float k) {
    vec2 d = p - c;
    float t = length(d);
    if (t >= r || t < 0.001) return p;
    float q = t / r;
    if (k > 0.0) q = mix(1.0, smoothstep(0.0, r / t, q), k * 0.75);
    else q = mix(1.0, pow(q, 1.0 + k * 0.75) * r / t, 1.0 - q);
    return c + d * q;
}
vec2 pinch(vec2 p, vec2 c, float r, float k) {
    vec2 d = p - c;
    float t = length(d);
    if (t >= r || t < 0.001) return p;
    return c + d * pow(t / r, -0.6 * k);
}
vec3 scan(vec3 c, vec2 p, float width, float sharp, float opacity) {
    float w = max(1.0, width);
    float x = abs(fract(p.y / (2.0 * w)) - 0.5) * 2.0;
    float e = max(0.02, 0.5 * (1.0 - sharp));
    return mix(c, c * smoothstep(0.5 - e, 0.5 + e, x), opacity);
}
vec3 vign(vec3 c, vec2 p, float k, float r) {
    float d = length((p - frame * 0.5) / (max(frame.x, frame.y) * 0.5)) / max(0.05, r);
    return c * (1.0 - clamp(k * 0.5, 0.0, 1.0) * smoothstep(0.25, 1.25, d));
}
//# copy
vec4 effect(vec2 p) { return at(p); }
//# flip
vec4 effect(vec2 p) { return texture2D(s, vec2(v.x, 1.0 - v.y)); }
//# turn
uniform vec4 spin;
vec4 effect(vec2 p) { vec2 c = v - 0.5; return texture2D(s, vec2(dot(c, spin.xy), dot(c, spin.zw)) + 0.5); }
//# shrink
uniform vec2 cell;
vec4 effect(vec2 p) { return (texture2D(s, v + cell * vec2(-0.25, -0.25)) + texture2D(s, v + cell * vec2(0.25, -0.25)) + texture2D(s, v + cell * vec2(-0.25, 0.25)) + texture2D(s, v + cell * vec2(0.25, 0.25))) * 0.25; }
//# gauss
uniform vec2 cell;
uniform float sigma;
uniform float flat_;
vec4 effect(vec2 p) {
    vec4 sum = texture2D(s, v);
    float total = 1.0;
    for (int i = 1; i <= 12; i++) {
        float x = float(i);
        float w = flat_ > 0.5 ? step(x, sigma) : exp(-x * x / (2.0 * sigma * sigma));
        sum += (texture2D(s, v + cell * x) + texture2D(s, v - cell * x)) * w;
        total += 2.0 * w;
    }
    return sum / total;
}
//# region
uniform sampler2D b;
uniform vec4 area;
vec4 effect(vec2 p) { float d = length(p - area.xy); return mix(texture2D(b, v), at(p), smoothstep(area.z, area.w, d)); }
//# mixer
uniform sampler2D b;
uniform float amount;
vec4 effect(vec2 p) { return mix(at(p), texture2D(b, v), amount); }
//# film
uniform float l_exposure;
uniform float l_contrast;
uniform float l_saturation;
uniform float l_split;
uniform float p_intensity;
uniform float p_vignette;
uniform float p_contrast;
uniform vec3 l_lift;
uniform vec3 l_gamma;
uniform vec3 l_gain;
uniform vec3 l_shadow;
uniform vec3 l_high;
uniform vec3 l_mixR;
uniform vec3 l_mixG;
uniform vec3 l_mixB;
uniform float extra;
vec4 effect(vec2 p) {
    vec3 o = at(p).rgb;
    vec3 c = o * l_exposure;
    c = (c - 0.435) * l_contrast + 0.435;
    c = l_gain * (c + l_lift * (1.0 - c));
    c = pow(max(c, 0.0), 1.0 / max(l_gamma, vec3(0.05)));
    float y = luma(c);
    c += l_shadow * ((1.0 - y) * (1.0 - y) * l_split) + l_high * (y * y * l_split);
    c = vec3(dot(c, l_mixR), dot(c, l_mixG), dot(c, l_mixB));
    y = luma(c);
    c = clamp(vec3(y) + (c - y) * l_saturation, 0.0, 1.0);
    c = mix(o, c, p_intensity);
    if (extra > 1.5) c = gam((lin(c) - 0.5) * p_contrast + 0.5);
    else if (extra > 0.5) c = vign(c, p, p_vignette * 1.6, 1.2);
    return vec4(c, 1.0);
}
//# film.mono
uniform vec4 p_color;
uniform float p_intensity;
vec4 effect(vec2 p) { vec3 c = at(p).rgb; return vec4(mix(c, luma(c) * p_color.rgb * 1.6, p_intensity), 1.0); }
//# tone.exposure
uniform float p_ev;
vec4 effect(vec2 p) { return vec4(gam(lin(at(p).rgb) * pow(2.0, p_ev)), 1.0); }
//# tone.controls
uniform float p_brightness;
uniform float p_contrast;
uniform float p_saturation;
vec4 effect(vec2 p) {
    vec3 c = lin(at(p).rgb);
    c = mix(vec3(luma(c)), c, p_saturation);
    return vec4(gam((c - 0.5) * p_contrast + 0.5 + p_brightness), 1.0);
}
//# tone.vibrance
uniform float p_amount;
vec4 effect(vec2 p) {
    vec3 c = at(p).rgb;
    float m = max(c.r, max(c.g, c.b));
    float a = (m - (c.r + c.g + c.b) / 3.0) * (-p_amount * 3.0);
    return vec4(mix(c, vec3(m), a), 1.0);
}
//# tone.gamma
uniform float p_power;
vec4 effect(vec2 p) { return vec4(gam(pow(lin(at(p).rgb), vec3(p_power))), 1.0); }
//# tone.temperature
uniform vec3 balance;
vec4 effect(vec2 p) { return vec4(gam(lin(at(p).rgb) * balance), 1.0); }
//# tone.whitePoint
uniform vec4 p_color;
vec4 effect(vec2 p) { return vec4(gam(lin(at(p).rgb) * lin(p_color.rgb)), 1.0); }
//# tone.hue
uniform float p_angle;
vec4 effect(vec2 p) {
    vec3 c = at(p).rgb;
    vec3 k = vec3(0.57735);
    float a = cos(p_angle);
    return vec4(c * a + cross(k, c) * sin(p_angle) + k * dot(k, c) * (1.0 - a), 1.0);
}
//# tone.curve
uniform float p_points[5];
float curve(float x) {
    x = clamp(x, 0.0, 1.0) * 4.0;
    float t;
    float a;
    float b;
    float c;
    float d;
    if (x < 1.0) { t = x; b = p_points[0]; c = p_points[1]; a = 2.0 * b - c; d = p_points[2]; }
    else if (x < 2.0) { t = x - 1.0; a = p_points[0]; b = p_points[1]; c = p_points[2]; d = p_points[3]; }
    else if (x < 3.0) { t = x - 2.0; a = p_points[1]; b = p_points[2]; c = p_points[3]; d = p_points[4]; }
    else { t = x - 3.0; a = p_points[2]; b = p_points[3]; c = p_points[4]; d = 2.0 * c - b; }
    return b + 0.5 * t * (c - a + t * (2.0 * a - 5.0 * b + 4.0 * c - d + t * (3.0 * (b - c) + d - a)));
}
vec4 effect(vec2 p) { vec3 c = at(p).rgb; return vec4(curve(c.r), curve(c.g), curve(c.b), 1.0); }
//# tone.rgbCurves
uniform float p_curves[15];
float seg(float x, float a, float b, float c, float d, float e) {
    x = clamp(x, 0.0, 1.0) * 4.0;
    if (x < 1.0) return mix(a, b, x);
    if (x < 2.0) return mix(b, c, x - 1.0);
    if (x < 3.0) return mix(c, d, x - 2.0);
    return mix(d, e, x - 3.0);
}
vec4 effect(vec2 p) {
    vec3 c = at(p).rgb;
    return vec4(seg(c.r, p_curves[0], p_curves[1], p_curves[2], p_curves[3], p_curves[4]), seg(c.g, p_curves[5], p_curves[6], p_curves[7], p_curves[8], p_curves[9]), seg(c.b, p_curves[10], p_curves[11], p_curves[12], p_curves[13], p_curves[14]), 1.0);
}
//# tone.highlightShadow
uniform sampler2D b;
uniform float p_shadows;
uniform float p_highlights;
vec4 effect(vec2 p) {
    vec3 c = lin(at(p).rgb);
    float y = luma(lin(texture2D(b, v).rgb));
    float d = pow(1.0 - clamp(y, 0.0, 1.0), 4.0) * p_shadows;
    c *= d > 0.0 ? 1.0 + d * 2.0 : 1.0 + d * 0.8;
    c *= 1.0 - (1.0 - p_highlights) * 0.6 * smoothstep(0.2, 0.9, y);
    return vec4(gam(c), 1.0);
}
//# tone.clamp
uniform float p_low;
uniform float p_high;
vec4 effect(vec2 p) { return vec4(clamp(at(p).rgb, p_low, p_high), 1.0); }
//# tone.invert
vec4 effect(vec2 p) { return vec4(1.0 - at(p).rgb, 1.0); }
//# light.bloom
uniform sampler2D b;
uniform float p_intensity;
vec4 effect(vec2 p) { vec3 c = at(p).rgb; vec3 g = texture2D(b, v).rgb; return vec4(mix(c, screen(c, g * g), p_intensity), 1.0); }
//# light.gloom
uniform sampler2D b;
uniform float p_intensity;
vec4 effect(vec2 p) { vec3 c = at(p).rgb; vec3 g = texture2D(b, v).rgb; return vec4(mix(c, min(c, g) * (0.35 + 0.65 * g), p_intensity), 1.0); }
//# light.vignette
uniform float p_intensity;
uniform float p_radius;
vec4 effect(vec2 p) { return vec4(vign(at(p).rgb, p, p_intensity, p_radius), 1.0); }
//# light.vignetteAt
uniform vec2 p_center;
uniform float p_radius;
uniform float p_intensity;
uniform float p_falloff;
uniform float side;
vec4 effect(vec2 p) {
    float r = max(1.0, p_radius * side);
    float d = length(p - p_center);
    return vec4(at(p).rgb * (1.0 - clamp(p_intensity * 0.5, 0.0, 1.0) * smoothstep(r * (1.0 - p_falloff * 0.8), r * (1.0 + p_falloff), d)), 1.0);
}
//# light.spot
uniform vec2 p_position;
uniform vec2 p_target;
uniform float p_brightness;
uniform float p_concentration;
uniform vec4 p_color;
uniform float side;
vec4 effect(vec2 p) {
    vec3 l = vec3(p_position, side * 1.2);
    vec3 ray = normalize(vec3(p, 0.0) - l);
    vec3 aim = normalize(vec3(p_target, 0.0) - l);
    float k = pow(max(dot(ray, aim), 0.0), 1.2 / max(p_concentration, 0.001));
    return vec4(gam(lin(at(p).rgb) * lin(p_color.rgb) * k * p_brightness), 1.0);
}
//# light.sunbeams
uniform vec2 p_center;
uniform float p_sunRadius;
uniform float p_striationRadius;
uniform float p_striationStrength;
uniform float p_striationContrast;
uniform float p_time;
uniform vec4 p_color;
uniform float side;
vec4 effect(vec2 p) {
    vec2 d = p - p_center;
    float t = length(d) / side;
    float a = atan(d.y, d.x);
    float r = max(0.005, p_sunRadius);
    float core = exp(-max(0.0, t - r * 0.5) * max(0.0, t - r * 0.5) / (r * r * 0.7 + 0.0005));
    float n = noise(vec2(a * 9.0 + p_time * 20.0, p_time * 7.0)) * 0.6 + noise(vec2(a * 23.0 - p_time * 13.0, 3.0)) * 0.4;
    float rays = pow(clamp(n, 0.0, 1.0), max(0.3, p_striationContrast)) * p_striationStrength * exp(-t * 3.2 / max(0.1, p_striationRadius));
    return vec4(at(p).rgb + p_color.rgb * (core + rays), 1.0);
}
//# light.halo
uniform vec2 p_center;
uniform float p_haloRadius;
uniform float p_haloWidth;
uniform float p_striationStrength;
uniform vec4 p_color;
uniform float side;
vec4 effect(vec2 p) {
    vec2 d = p - p_center;
    float t = length(d) / side;
    float x = (t - p_haloRadius) / max(0.004, p_haloWidth);
    float a = atan(d.y, d.x);
    float ring = exp(-x * x * 2.0) * (1.0 - 0.4 * p_striationStrength * noise(vec2(a * 30.0, 1.0)));
    vec3 hue = clamp(vec3(1.0 - x * 0.6, 1.0 - abs(x) * 0.7, 1.0 + x * 0.6), 0.0, 1.3);
    return vec4(screen(at(p).rgb, p_color.rgb * hue * max(ring, 0.0)), 1.0);
}
//# light.star
uniform vec2 p_center;
uniform float p_radius;
uniform float p_crossScale;
uniform float p_crossAngle;
uniform float p_crossOpacity;
uniform float p_crossWidth;
uniform vec4 p_color;
uniform float side;
vec4 effect(vec2 p) {
    vec2 d = rot((p - p_center) / side, -p_crossAngle);
    float r = max(0.004, p_radius);
    float core = exp(-dot(d, d) / (r * r * 0.35));
    float w = 0.0012 * max(0.2, p_crossWidth);
    float len = r * 0.35 * max(0.5, p_crossScale) * 0.4;
    float cross_ = exp(-abs(d.y) / w) * exp(-abs(d.x) / len) + exp(-abs(d.x) / w) * exp(-abs(d.y) / len);
    return vec4(at(p).rgb + p_color.rgb * (core + cross_ * pow(2.0, p_crossOpacity * 0.5 + 1.0)), 1.0);
}
//# retro.grain
uniform float p_amount;
uniform float p_size;
uniform float p_animate;
vec4 effect(vec2 p) {
    vec3 c = at(p).rgb;
    vec2 q = floor(p / max(1.0, p_size * max(1.0, u * 1.5)));
    if (p_animate > 0.5) q += floor(vec2(mod(clock * 30.0 * 137.0, 251.0), mod(clock * 30.0 * 211.0, 241.0)));
    return vec4(mix(c, overlay(c, vec3(hash(q))), p_amount), 1.0);
}
//# retro.dither
uniform float p_intensity;
vec4 effect(vec2 p) { return vec4(at(p).rgb + (hash(floor(p)) - 0.5) * 0.12 * p_intensity, 1.0); }
//# retro.posterize
uniform float p_levels;
vec4 effect(vec2 p) { float n = max(2.0, floor(p_levels + 0.5)); return vec4(min(floor(at(p).rgb * n) / (n - 1.0), 1.0), 1.0); }
//# retro.rgbSplit
uniform float p_offset;
uniform float p_angle;
vec4 effect(vec2 p) { vec2 d = vec2(cos(p_angle), sin(p_angle)) * p_offset * u; return vec4(at(p - d).r, at(p).g, at(p + d).b, 1.0); }
//# retro.scanlines
uniform float p_width;
uniform float p_sharpness;
uniform float p_opacity;
vec4 effect(vec2 p) { return vec4(scan(at(p).rgb, p, p_width * u, p_sharpness, p_opacity), 1.0); }
//# retro.crt
uniform float p_curvature;
uniform float p_scanOpacity;
vec4 effect(vec2 p) {
    vec2 q = p_curvature > 0.001 ? bump(p, frame * 0.5, max(frame.x, frame.y) * 0.75, p_curvature) : p;
    return vec4(vign(scan(at(q).rgb, p, 3.0 * u, 0.7, p_scanOpacity), p, 0.9, 1.1), 1.0);
}
//# retro.halftoneDot
uniform vec2 p_center;
uniform float p_angle;
uniform float p_width;
uniform float p_sharpness;
vec4 effect(vec2 p) {
    vec2 q = rot(p - p_center, -p_angle) * PI / max(1.0, p_width * u);
    float w = (cos(q.x) * cos(q.y)) * 0.5 + 0.5;
    float e = max(0.01, 0.5 * (1.0 - p_sharpness));
    return vec4(vec3(smoothstep(0.5 - e, 0.5 + e, luma(at(p).rgb) + (w - 0.5) * 0.9)), 1.0);
}
//# retro.halftoneLine
uniform vec2 p_center;
uniform float p_angle;
uniform float p_width;
uniform float p_sharpness;
vec4 effect(vec2 p) {
    float w = cos(rot(p - p_center, -p_angle).y * 2.0 * PI / max(1.0, p_width * u)) * 0.5 + 0.5;
    float e = max(0.01, 0.5 * (1.0 - p_sharpness));
    return vec4(vec3(smoothstep(0.5 - e, 0.5 + e, luma(at(p).rgb) + (w - 0.5) * 0.9)), 1.0);
}
//# retro.halftoneHatch
uniform vec2 p_center;
uniform float p_angle;
uniform float p_width;
uniform float p_sharpness;
vec4 effect(vec2 p) {
    vec2 q = rot(p - p_center, -p_angle) * 2.0 * PI / max(1.0, p_width * u);
    float w = max(cos(q.x), cos(q.y)) * 0.5 + 0.5;
    float e = max(0.01, 0.5 * (1.0 - p_sharpness));
    return vec4(vec3(smoothstep(0.5 - e, 0.5 + e, luma(at(p).rgb) + (w - 0.65) * 0.9)), 1.0);
}
//# retro.halftoneCircle
uniform vec2 p_center;
uniform float p_width;
uniform float p_sharpness;
vec4 effect(vec2 p) {
    float w = cos(length(p - p_center) * 2.0 * PI / max(1.0, p_width * u)) * 0.5 + 0.5;
    float e = max(0.01, 0.5 * (1.0 - p_sharpness));
    return vec4(vec3(smoothstep(0.5 - e, 0.5 + e, luma(at(p).rgb) + (w - 0.5) * 0.9)), 1.0);
}
//# retro.cmyk
uniform vec2 p_center;
uniform float p_width;
uniform float p_angle;
uniform float p_sharpness;
uniform float p_gcr;
uniform float p_ucr;
float ink(vec2 p, float value, float a) {
    vec2 q = rot(p - p_center, -(p_angle + a)) * PI / max(1.0, p_width * u);
    float w = (cos(q.x) * cos(q.y)) * 0.5 + 0.5;
    float e = max(0.01, 0.5 * (1.0 - p_sharpness));
    return smoothstep(0.5 - e, 0.5 + e, value + (w - 0.5) * 0.9);
}
vec4 effect(vec2 p) {
    vec3 c = 1.0 - at(p).rgb;
    float k = min(c.r, min(c.g, c.b));
    float under = k * mix(p_ucr, 1.0, k) * p_gcr;
    c = max(c - under, 0.0);
    vec3 a = vec3(ink(p, c.r, 0.2618), ink(p, c.g, 1.309), ink(p, c.b, 0.0));
    return vec4((1.0 - a) * (1.0 - ink(p, under, 0.7854)), 1.0);
}
//# art.comic
vec4 effect(vec2 p) {
    float d = max(1.0, u * 1.6);
    vec3 c = at(p).rgb;
    float a = luma(at(p + vec2(-d, d)).rgb), b = luma(at(p + vec2(0.0, d)).rgb), e = luma(at(p + vec2(d, d)).rgb);
    float f = luma(at(p + vec2(-d, 0.0)).rgb), g = luma(at(p + vec2(d, 0.0)).rgb);
    float h = luma(at(p + vec2(-d, -d)).rgb), i = luma(at(p + vec2(0.0, -d)).rgb), j = luma(at(p + vec2(d, -d)).rgb);
    float x = e + 2.0 * g + j - a - 2.0 * f - h;
    float y = a + 2.0 * b + e - h - 2.0 * i - j;
    float edge = smoothstep(0.18, 0.5, sqrt(x * x + y * y));
    vec3 q = floor(c * 5.0 + 0.5) / 5.0;
    vec2 r = rot(p, 0.7854) * PI / max(2.0, 5.0 * u);
    float w = (cos(r.x) * cos(r.y)) * 0.5 + 0.5;
    q *= mix(0.72, 1.0, smoothstep(0.35, 0.65, luma(c) + (w - 0.5) * 0.9 + 0.12));
    return vec4(q * 1.08 * (1.0 - edge), 1.0);
}
//# art.crystallize
uniform vec2 p_center;
uniform float p_radius;
vec4 effect(vec2 p) {
    float r = max(2.0, p_radius * u * 1.6);
    vec2 g = (p - p_center) / r, b = floor(g), best = g;
    float m = 9.0;
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        vec2 q = b + vec2(float(x), float(y));
        q += hash2(q);
        float d = dot(q - g, q - g);
        if (d < m) { m = d; best = q; }
    }
    return at(best * r + p_center);
}
//# art.pointillize
uniform vec2 p_center;
uniform float p_radius;
vec4 effect(vec2 p) {
    float r = max(2.0, p_radius * u * 1.6);
    vec2 g = (p - p_center) / r, b = floor(g), best = g;
    float m = 9.0;
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        vec2 q = b + vec2(float(x), float(y));
        q += 0.25 + 0.5 * hash2(q);
        float d = dot(q - g, q - g);
        if (d < m) { m = d; best = q; }
    }
    vec3 c = at(best * r + p_center).rgb;
    return vec4(mix(c, vec3(1.0), smoothstep(0.42, 0.52, sqrt(m)) * 0.85), 1.0);
}
//# art.hexPixel
uniform vec2 p_center;
uniform float p_scale;
vec4 effect(vec2 p) {
    float r = max(2.0, p_scale * u);
    vec2 k = vec2(1.0, 1.7320508) * r;
    vec2 q = p - p_center;
    vec2 a = (floor(q / k) + 0.5) * k;
    vec2 b = (floor(q / k - 0.5) + 1.0) * k;
    return at((dot(q - a, q - a) < dot(q - b, q - b) ? a : b) + p_center);
}
//# art.pixelate
uniform vec2 p_center;
uniform float p_scale;
vec4 effect(vec2 p) {
    float r = max(2.0, p_scale * u);
    vec2 q = (floor((p - p_center) / r) + 0.5) * r + p_center;
    float d = r * 0.25;
    return (at(q + vec2(-d, -d)) + at(q + vec2(d, -d)) + at(q + vec2(-d, d)) + at(q + vec2(d, d))) * 0.25;
}
//# art.edgeWork
uniform sampler2D b;
vec4 effect(vec2 p) { return vec4(vec3(smoothstep(0.0, 0.03, luma(texture2D(b, v).rgb) - luma(at(p).rgb))), 1.0); }
//# art.lineArt
uniform float p_noiseLevel;
uniform float p_sharpness;
uniform float p_edgeIntensity;
uniform float p_threshold;
uniform float p_contrast;
float y_(vec2 p) { return luma(at(p).rgb); }
vec4 effect(vec2 p) {
    float d = max(1.0, u * 1.4);
    float x = y_(p + vec2(d, d)) + 2.0 * y_(p + vec2(d, 0.0)) + y_(p + vec2(d, -d)) - y_(p + vec2(-d, d)) - 2.0 * y_(p + vec2(-d, 0.0)) - y_(p + vec2(-d, -d));
    float y = y_(p + vec2(-d, d)) + 2.0 * y_(p + vec2(0.0, d)) + y_(p + vec2(d, d)) - y_(p + vec2(-d, -d)) - 2.0 * y_(p + vec2(0.0, -d)) - y_(p + vec2(d, -d));
    float g = max(0.0, sqrt(x * x + y * y) - p_noiseLevel) * (0.65 + 0.5 * p_sharpness) * p_edgeIntensity;
    return vec4(vec3(1.0 - clamp((g - p_threshold) * max(1.0, p_contrast * 0.2) + 0.1 * step(p_threshold, g), 0.0, 1.0)), 1.0);
}
//# edges
uniform float p_intensity;
vec4 effect(vec2 p) {
    float d = max(1.0, u);
    vec3 a = at(p + vec2(d, d)).rgb - at(p - vec2(d, d)).rgb;
    vec3 b = at(p + vec2(d, -d)).rgb - at(p - vec2(d, -d)).rgb;
    return vec4(sqrt(a * a + b * b) * p_intensity * 1.6, 1.0);
}
//# art.edgesGlow
uniform sampler2D b;
uniform float p_glow;
vec4 effect(vec2 p) { vec3 c = at(p).rgb; return vec4(c + texture2D(b, v).rgb * p_glow * 1.8, 1.0); }
//# art.thermal
vec4 effect(vec2 p) {
    float y = luma(at(p).rgb);
    vec3 c = mix(vec3(0.0, 0.0, 0.25), vec3(0.45, 0.0, 0.65), smoothstep(0.0, 0.25, y));
    c = mix(c, vec3(0.95, 0.15, 0.1), smoothstep(0.25, 0.5, y));
    c = mix(c, vec3(1.0, 0.8, 0.1), smoothstep(0.5, 0.78, y));
    return vec4(mix(c, vec3(1.0), smoothstep(0.78, 1.0, y)), 1.0);
}
//# art.xray
vec4 effect(vec2 p) { float y = pow(1.0 - luma(at(p).rgb), 1.4); return vec4(mix(vec3(0.0, 0.02, 0.06), vec3(0.82, 0.93, 1.0), y), 1.0); }
//# art.falseColor
uniform vec4 p_color0;
uniform vec4 p_color1;
vec4 effect(vec2 p) { return vec4(mix(p_color0.rgb, p_color1.rgb, luma(at(p).rgb)), 1.0); }
//# art.spotColor
uniform vec4 p_target;
uniform vec4 p_replacement;
uniform float p_closeness;
uniform float p_contrast;
vec4 effect(vec2 p) {
    vec3 c = at(p).rgb;
    float y = luma(c);
    float d = length(c / (c.r + c.g + c.b + 0.05) - p_target.rgb / (p_target.r + p_target.g + p_target.b + 0.05));
    float k = 1.0 - smoothstep(p_closeness * p_contrast, p_closeness + 0.02, d);
    vec3 t = p_replacement.rgb * (y / max(0.05, luma(p_target.rgb)));
    return vec4(mix(vec3(y), mix(c, t, 0.6), k), 1.0);
}
//# art.colorMap
uniform vec4 p_colorA;
uniform vec4 p_colorB;
uniform vec4 p_colorC;
vec4 effect(vec2 p) { float y = luma(at(p).rgb) * 2.0; return vec4(y < 1.0 ? mix(p_colorA.rgb, p_colorB.rgb, y) : mix(p_colorB.rgb, p_colorC.rgb, y - 1.0), 1.0); }
//# art.morphSketch
uniform float p_radius;
uniform float p_contrast;
vec4 effect(vec2 p) {
    vec3 a = at(p).rgb, b = a;
    float r = max(1.0, p_radius * u);
    for (int i = 0; i < 8; i++) {
        float t = float(i) * PI / 4.0;
        vec3 c = at(p + vec2(cos(t), sin(t)) * r).rgb;
        a = max(a, c);
        b = min(b, c);
    }
    return vec4(vec3((1.0 - luma(a - b) * 1.4 - 0.5) * p_contrast + 0.5), 1.0);
}
//# distort.bulge
uniform vec2 p_center;
uniform float p_radius;
uniform float p_scale;
uniform float side;
vec4 effect(vec2 p) { return at(bump(p, p_center, p_radius * side, p_scale)); }
//# distort.pinch
uniform vec2 p_center;
uniform float p_radius;
uniform float p_scale;
uniform float side;
vec4 effect(vec2 p) { return at(pinch(p, p_center, p_radius * side, p_scale)); }
//# distort.twirl
uniform vec2 p_center;
uniform float p_radius;
uniform float p_angle;
uniform float side;
vec4 effect(vec2 p) {
    vec2 d = p - p_center;
    float q = length(d) / max(1.0, p_radius * side);
    if (q < 1.0) d = rot(d, -p_angle * (1.0 - q) * (1.0 - q));
    return at(p_center + d);
}
//# distort.vortex
uniform vec2 p_center;
uniform float p_radius;
uniform float p_angle;
uniform float side;
vec4 effect(vec2 p) {
    vec2 d = p - p_center;
    float q = length(d) / max(1.0, p_radius * side);
    if (q < 1.0) d = rot(d, -p_angle * pow(1.0 - q, 3.0));
    return at(p_center + d);
}
//# distort.hole
uniform vec2 p_center;
uniform float p_radius;
uniform float side;
vec4 effect(vec2 p) {
    vec2 d = p - p_center;
    float t = length(d), r = max(1.0, p_radius * side);
    if (t < r) return vec4(0.0, 0.0, 0.0, 1.0);
    return at(p_center + d * (t - r * r / t) / t);
}
//# distort.splash
uniform vec2 p_center;
uniform float p_radius;
uniform float side;
vec4 effect(vec2 p) {
    vec2 d = p - p_center;
    float t = max(0.001, length(d));
    return at(p_center + d * min(t, max(1.0, p_radius * side)) / t);
}
//# distort.lightTunnel
uniform vec2 p_center;
uniform float p_rotation;
uniform float p_radius;
uniform float side;
vec4 effect(vec2 p) {
    vec2 d = p - p_center;
    float t = length(d), r = max(1.0, p_radius * side);
    if (t > r) d = rot(d * r * r / (t * t), p_rotation * (t - r) / r);
    return at(p_center + d);
}
//# distort.glass
uniform vec2 p_center;
uniform float p_scale;
vec4 effect(vec2 p) {
    vec2 q = (p - p_center) / max(4.0, 16.0 * u);
    return at(p + (vec2(noise(q), noise(q + 57.0)) - 0.5) * p_scale * u * 0.5);
}
//# distort.selfDisplace
uniform sampler2D b;
uniform float p_scale;
vec4 effect(vec2 p) { return at(p + (luma(texture2D(b, v).rgb) - 0.5) * p_scale * u); }
//# distort.kaleidoscope
uniform vec2 p_center;
uniform float p_count;
uniform float p_angle;
vec4 effect(vec2 p) {
    vec2 d = p - p_center;
    float k = PI / max(2.0, floor(p_count + 0.5));
    float a = mod(atan(d.y, d.x) - p_angle, 2.0 * k);
    a = abs(a - k) + p_angle;
    vec2 q = (p_center + vec2(cos(a), sin(a)) * length(d)) / frame;
    return at((1.0 - abs(1.0 - mod(q, 2.0))) * frame);
}
//# blur.pixelFace
uniform float p_scale;
uniform vec4 area;
vec4 effect(vec2 p) {
    float r = max(2.0, p_scale * u);
    vec2 q = (floor((p - frame * 0.5) / r) + 0.5) * r + frame * 0.5;
    float d = r * 0.25;
    vec4 c = (at(q + vec2(-d, -d)) + at(q + vec2(d, -d)) + at(q + vec2(-d, d)) + at(q + vec2(d, d))) * 0.25;
    return mix(c, at(p), smoothstep(area.z, area.w, length(p - area.xy)));
}
//# blur.disc
uniform float p_radius;
uniform float p_ringAmount;
uniform float p_ringSize;
uniform float p_softness;
vec4 effect(vec2 p) {
    vec3 sum = vec3(0.0);
    float total = 0.0;
    float r = p_radius * u;
    for (int i = 0; i < 48; i++) {
        float q = sqrt((float(i) + 0.5) / 48.0);
        float a = float(i) * 2.3999632;
        vec3 c = lin(at(p + vec2(cos(a), sin(a)) * q * r).rgb);
        float w = 1.0 + p_ringAmount * 4.0 * step(1.0 - max(0.02, p_ringSize), q);
        w *= mix(1.0, 1.0 - smoothstep(0.6, 1.0, q), clamp(p_softness * 0.1, 0.0, 1.0));
        sum += c * w;
        total += w;
    }
    return vec4(gam(sum / total), 1.0);
}
//# blur.motion
uniform float p_radius;
uniform float p_angle;
vec4 effect(vec2 p) {
    vec2 d = vec2(cos(p_angle), sin(p_angle)) * p_radius * u / 12.0;
    vec4 sum = at(p);
    for (int i = 1; i <= 12; i++) sum += at(p + d * float(i)) + at(p - d * float(i));
    return sum / 25.0;
}
//# blur.zoom
uniform vec2 p_center;
uniform float p_amount;
vec4 effect(vec2 p) {
    vec2 d = (p - p_center) * p_amount * 0.006 / 24.0;
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 24; i++) sum += at(p - d * float(i));
    return sum / 24.0;
}
//# person
uniform sampler2D b;
uniform sampler2D m;
vec4 effect(vec2 p) { return mix(texture2D(b, v), at(p), smoothstep(0.25, 0.75, texture2D(m, vec2(v.x, 1.0 - v.y)).r)); }
//# sharp.unsharp
uniform sampler2D b;
uniform float p_intensity;
vec4 effect(vec2 p) { vec3 c = at(p).rgb; return vec4(c + (c - texture2D(b, v).rgb) * p_intensity, 1.0); }
//# warp
uniform vec4 one;
uniform vec4 two;
uniform float squeeze;
vec2 move(vec2 p, vec4 k) { if (k.z < 0.5) return p; return squeeze > 0.5 ? pinch(p, k.xy, k.z, k.w) : bump(p, k.xy, k.z, k.w); }
vec4 effect(vec2 p) { return at(move(move(p, two), one)); }
//# face.longChin
uniform vec2 chin;
uniform float roll;
uniform float reach;
uniform float p_amount;
vec4 effect(vec2 p) {
    vec2 d = rot(p - chin, -roll);
    float q = length(d) / max(1.0, reach);
    if (q < 1.0) d.y += p_amount * reach * 0.55 * (1.0 - q) * (1.0 - q);
    return at(chin + rot(d, roll));
}
//# face.skinSmooth
uniform sampler2D b;
uniform float p_amount;
uniform float roll;
uniform vec4 oval;
uniform vec4 eyes;
uniform float eye;
uniform vec4 lips;
float inside(vec2 p, vec2 c, vec2 r, float feather) { return 1.0 - smoothstep(1.0 - feather, 1.0, length(rot(p - c, -roll) / max(r, vec2(1.0)))); }
vec4 effect(vec2 p) {
    float k = inside(p, oval.xy, oval.zw, 0.35);
    if (eye > 0.5) {
        k *= 1.0 - inside(p, eyes.xy, vec2(eye, eye * 0.75), 0.5);
        k *= 1.0 - inside(p, eyes.zw, vec2(eye, eye * 0.75), 0.5);
    }
    if (lips.z > 0.5) k *= 1.0 - inside(p, lips.xy, lips.zw, 0.5);
    vec3 c = at(p).rgb;
    vec3 g = texture2D(b, v).rgb;
    float edge = 1.0 - smoothstep(0.06, 0.22, length(c - g));
    return vec4(mix(c, g + (c - g) * 0.15, k * p_amount * mix(0.45, 1.0, edge)), 1.0);
}
//# face.skinTone
uniform vec3 balance;
uniform float p_evenness;
uniform float roll;
uniform vec4 oval;
vec4 effect(vec2 p) {
    vec3 o = at(p).rgb;
    vec3 c = lin(o) * balance;
    c = mix(vec3(luma(c)), c, 1.0 - 0.25 * p_evenness);
    c = gam((c - 0.5) * (1.0 - 0.1 * p_evenness) + 0.5 + 0.03 * p_evenness);
    float k = 1.0 - smoothstep(0.6, 1.0, length(rot(p - oval.xy, -roll) / max(oval.zw, vec2(1.0))));
    return vec4(mix(o, c, k), 1.0);
}
//# face.lipstick
uniform sampler2D i;
uniform vec4 box;
uniform vec4 p_color;
uniform float p_opacity;
uniform float p_gloss;
vec4 effect(vec2 p) {
    vec3 c = at(p).rgb;
    vec2 q = (p - box.xy) / max(box.zw, vec2(1.0));
    if (q.x < 0.0 || q.y < 0.0 || q.x > 1.0 || q.y > 1.0) return vec4(c, 1.0);
    float k = texture2D(i, vec2(q.x, 1.0 - q.y)).r;
    float y = luma(c);
    vec3 t = p_color.rgb + (y - luma(p_color.rgb));
    t = (t - 0.5) * (1.0 + 0.25 * p_gloss) + 0.5 + 0.12 * p_gloss * smoothstep(0.35, 0.7, y);
    return vec4(mix(c, clamp(t, 0.0, 1.0), k * p_opacity), 1.0);
}
//# stamp
uniform sampler2D i;
uniform vec3 placeX;
uniform vec3 placeY;
uniform float opacity;
vec4 effect(vec2 p) {
    vec2 q = vec2(dot(placeX, vec3(p, 1.0)), dot(placeY, vec3(p, 1.0)));
    vec2 e = step(vec2(0.0), q) * step(q, vec2(1.0));
    vec4 t = texture2D(i, clamp(q, 0.0, 1.0)) * (e.x * e.y * opacity);
    return vec4(at(p).rgb * (1.0 - t.a) + t.rgb, 1.0);
}
//# layer
uniform sampler2D i;
uniform sampler2D b;
uniform vec3 placeX;
uniform vec3 placeY;
uniform float opacity;
uniform float mode;
uniform vec4 oval;
uniform float ovalRoll;
uniform float feather;
uniform float colorMatch;
uniform vec4 solid;
vec3 hueOf(vec3 c, float y) {
    c += y - luma(c);
    float n = min(c.r, min(c.g, c.b)), x = max(c.r, max(c.g, c.b));
    if (n < 0.0) c = y + (c - y) * y / max(0.0001, y - n);
    if (x > 1.0) c = y + (c - y) * (1.0 - y) / max(0.0001, x - y);
    return c;
}
float sat(vec3 c) { return max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b)); }
vec3 withSat(vec3 c, float k) { float n = min(c.r, min(c.g, c.b)); float x = max(c.r, max(c.g, c.b)); return x > n ? (c - n) * k / (x - n) : vec3(0.0); }
vec3 soft(vec3 a, vec3 t) { vec3 d = mix(((16.0 * a - 12.0) * a + 4.0) * a, sqrt(a), step(0.25, a)); return mix(a - (1.0 - 2.0 * t) * a * (1.0 - a), a + (2.0 * t - 1.0) * (d - a), step(0.5, t)); }
vec3 blend(vec3 a, vec3 t) {
    if (mode < 0.5) return t;
    if (mode < 1.5) return a * t;
    if (mode < 2.5) return screen(a, t);
    if (mode < 3.5) return overlay(a, t);
    if (mode < 4.5) return soft(a, t);
    if (mode < 5.5) return overlay(t, a);
    if (mode < 6.5) return min(a, t);
    if (mode < 7.5) return max(a, t);
    if (mode < 8.5) return abs(a - t);
    if (mode < 9.5) return a + t - 2.0 * a * t;
    if (mode < 10.5) return hueOf(withSat(t, sat(a)), luma(a));
    if (mode < 11.5) return hueOf(withSat(a, sat(t)), luma(a));
    if (mode < 12.5) return hueOf(t, luma(a));
    if (mode < 13.5) return hueOf(a, luma(t));
    return min(a + t, 1.0);
}
vec4 effect(vec2 p) {
    vec3 c = at(p).rgb;
    vec4 t = solid;
    if (solid.a < 0.0) {
        vec2 q = vec2(dot(placeX, vec3(p, 1.0)), dot(placeY, vec3(p, 1.0)));
        if (q.x < 0.0 || q.y < 0.0 || q.x > 1.0 || q.y > 1.0) return vec4(c, 1.0);
        t = texture2D(i, q);
        if (t.a > 0.001) t.rgb /= t.a;
    }
    if (colorMatch > 0.001) t.rgb = mix(t.rgb, clamp(hueOf(texture2D(b, v).rgb, luma(t.rgb)), 0.0, 1.0), colorMatch);
    if (oval.z > 0.5) t.a *= 1.0 - smoothstep(1.0 - feather, 1.0, length(rot(p - oval.xy, -ovalRoll) / max(oval.zw, vec2(1.0))));
    return vec4(mix(c, clamp(blend(c, t.rgb), 0.0, 1.0), t.a * opacity), 1.0);
}
//# preset
uniform float kind;
vec4 effect(vec2 p) {
    vec3 c = at(p).rgb;
    float y = luma(c);
    if (kind < 0.5) c = mix(c, vec3(dot(c, vec3(0.393, 0.769, 0.189)), dot(c, vec3(0.349, 0.686, 0.168)), dot(c, vec3(0.272, 0.534, 0.131))), 0.9);
    else if (kind < 1.5) c = vec3((y - 0.5) * 1.45 + 0.46);
    else if (kind < 2.5) c = (mix(vec3(y), c, 1.15) - 0.5) * 1.22 + 0.52;
    else if (kind < 3.5) c = mix(vec3(y), c, 0.62) * 0.82 + 0.11;
    else if (kind < 4.5) c = gam(lin(c) * vec3(1.16, 1.0, 0.78));
    else c = gam(lin(c) * vec3(0.82, 0.98, 1.24));
    return vec4(c, 1.0);
}
//# solid
uniform vec4 p_color;
vec4 effect(vec2 p) { return vec4(p_color.rgb, 1.0); }
