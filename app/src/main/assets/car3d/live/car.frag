#version 300 es
// A photo studio around the car: a large panel above, one in front and soft light from both sides.
precision highp float;
in vec3 vPoint;
in vec3 vNormal;
in float vLight;
uniform vec3 uEye;
uniform vec3 uColour;
uniform vec4 uFinish;   // roughness, metal, opacity, clear coat
uniform float uGlow;
uniform float uFront;   // how much of the front panel mirrors in the car
out vec4 oColour;

const float PI = 3.14159265;
const vec3 AIR = vec3(0.6, 0.66, 0.74) * 0.45;

// Light seen in direction d from p when it falls through a panel (centre, two half sides, normal).
float panel(vec3 p, vec3 d, vec3 c, vec3 a, vec3 b, float blur) {
    vec3 n = cross(normalize(a), normalize(b));
    float along = dot(d, n);
    float t = dot(c - p, n) / (abs(along) < 1e-4 ? 1e-4 : along);
    if (t <= 0.0) return 0.0;
    vec3 hit = p + d * t - c;
    vec2 size = vec2(length(a), length(b));
    vec2 at = abs(vec2(dot(hit, a) / size.x, dot(hit, b) / size.y));
    vec2 edge = vec2(0.02 + blur * t);
    vec2 inside = 1.0 - smoothstep(size - edge, size + edge, at);
    vec2 spread = size / (size + edge * 0.5);
    return inside.x * inside.y * spread.x * spread.y;
}

vec3 mirrored(vec3 p, vec3 d, float rough) {
    float soft = 0.05 + rough * 0.7;
    vec3 room = AIR * mix(0.22, 1.0, smoothstep(-soft, soft, d.z));
    float blur = rough * rough * 1.6 + rough * 0.12;
    float top = panel(p, d, vec3(0.0, 0.0, 5.2), vec3(1.5, 0.0, 0.0), vec3(0.0, 3.0, 0.0), blur);
    float front = panel(p, d, vec3(1.5, -7.0, 2.5), vec3(1.95, 0.42, 0.0), vec3(0.0, 0.13, 0.48), blur);
    return room + vec3(7.4) * top + vec3(20.0) * front * uFront;
}

float lamp(vec3 p, vec3 n, vec3 at, float power) {
    vec3 to = at - p;
    float d2 = dot(to, to);
    return power * max(dot(n, to) / sqrt(d2), 0.0) / d2;
}

vec3 spread(vec3 p, vec3 n, float open) {
    float above = lamp(p, n, vec3(0.0, 0.0, 5.2), 134.0) * open * open;
    float sides = lamp(p, n, vec3(5.5, -1.0, 2.6), 95.0) + lamp(p, n, vec3(1.5, -7.0, 2.5), 83.0) + lamp(p, n, vec3(-5.0, -3.0, 3.0), 51.0);
    float cabin = lamp(p, n, vec3(0.0, -0.45, 1.38), 0.8) + lamp(p, n, vec3(0.0, 0.55, 1.38), 0.8) + lamp(p, n, vec3(0.0, 1.6, 1.38), 0.8);
    float inside = step(abs(p.x), 0.8) * step(-1.4, p.y) * step(p.y, 2.0) * step(p.z, 1.55);
    vec3 air = AIR * PI * mix(0.35, 1.0, n.z * 0.5 + 0.5) * open;
    return (air + above + sides * open + min(cabin, 3.0) * inside) / PI;
}

vec2 sheen(float rough, float facing) {
    vec4 r = rough * vec4(-1.0, -0.0275, -0.572, 0.022) + vec4(1.0, 0.0425, 1.04, -0.04);
    float a = min(r.x * r.x, exp2(-9.28 * facing)) * r.x + r.y;
    return vec2(-1.04, 1.04) * a + r.zw;
}

vec3 film(vec3 c) {
    const mat3 IN = mat3(0.842479, 0.042328, 0.042376, 0.078434, 0.878469, 0.078434, 0.079224, 0.079166, 0.879143);
    const mat3 OUT = mat3(1.196879, -0.052897, -0.052972, -0.098021, 1.151903, -0.098043, -0.099030, -0.098961, 1.151074);
    vec3 x = clamp((log2(max(IN * c, 1e-10)) + 12.47393) / 16.5, 0.0, 1.0);
    vec3 x2 = x * x;
    vec3 x4 = x2 * x2;
    x = 15.5 * x4 * x2 - 40.14 * x4 * x + 31.96 * x4 - 6.868 * x2 * x + 0.4298 * x2 + 0.1191 * x - 0.00232;
    x = pow(max(x, 0.0), vec3(1.18)) * 1.06;
    float grey = dot(x, vec3(0.2126, 0.7152, 0.0722));
    return clamp(OUT * mix(vec3(grey), x, 0.98), 0.0, 1.0);
}

void main() {
    vec3 look = normalize(uEye - vPoint);
    vec3 n = normalize(vNormal);
    if (dot(n, look) < 0.0) n = -n;
    float facing = max(dot(n, look), 0.001);
    float rough = uFinish.x;
    float open = vLight;
    vec3 back = reflect(-look, n);
    // What is hidden from the light is also hidden from the mirror image.
    float seen = clamp(pow(facing + open, exp2(-16.0 * rough - 1.0)) - 1.0 + open, 0.0, 1.0);

    vec3 base = mix(vec3(0.04), uColour, uFinish.y);
    vec2 split = sheen(rough, facing);
    vec3 shine = mirrored(vPoint, back, rough) * (base * split.x + split.y) * seen;
    vec3 body = uColour * (1.0 - uFinish.y) * spread(vPoint, n, open);
    float edge = pow(1.0 - facing, 5.0);
    float coat = (0.04 + 0.96 * edge) * uFinish.w;

    if (uFinish.z < 1.0) {
        // Glass: what it mirrors is added in full, its own tint only by its share.
        float mirror = 0.03 + 0.5 * edge;
        vec3 light = min(mirrored(vPoint, back, rough), vec3(3.0)) * mirror;
        float cover = clamp(uFinish.z + mirror, 0.0, 1.0);
        oColour = vec4(film((body * uFinish.z + light) / cover) * cover, cover);
        return;
    }
    vec3 all = (body + shine) * (1.0 - coat) + mirrored(vPoint, back, 0.03) * coat * seen + uColour * uGlow;
    oColour = vec4(film(all), 1.0);
}
