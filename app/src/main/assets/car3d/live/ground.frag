#version 300 es
// The soft shadow under the car.
precision highp float;
in vec2 vPoint;
uniform vec2 uSize;
out vec4 oColour;

void main() {
    vec2 out2 = abs(vPoint - vec2(0.0, -0.16)) - vec2(0.62, 2.02);
    float away = length(max(out2, 0.0)) + min(max(out2.x, out2.y), 0.0);
    float dark = 0.62 * (1.0 - smoothstep(-0.3, 0.6, away));
    // It has to be gone before the picture ends, or its cut edge shows.
    vec2 room = min(gl_FragCoord.xy, uSize - gl_FragCoord.xy) / uSize.y;
    dark *= smoothstep(0.0, 0.14, room.x) * smoothstep(0.0, 0.05, room.y);
    oColour = vec4(0.0, 0.0, 0.0, dark * dark * 1.35);
}
