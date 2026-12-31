#version 300 es
layout(location = 0) in vec3 aPoint;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 aLight;
uniform mat4 uCamera;
uniform mat4 uPiece;
uniform vec2 uWide;   // doors, trunk
out vec3 vPoint;
out vec3 vNormal;
out float vLight;

void main() {
    vec4 at = uPiece * vec4(aPoint, 1.0);
    vPoint = at.xyz;
    vNormal = mat3(uPiece) * aNormal;
    vLight = clamp(aLight.x + dot(aLight.yz - aLight.xx, uWide), 0.0, 1.0);
    gl_Position = uCamera * at;
}
