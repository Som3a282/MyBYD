#version 300 es
layout(location = 0) in vec2 aPoint;
uniform mat4 uCamera;
out vec2 vPoint;

void main() {
    vPoint = aPoint;
    gl_Position = uCamera * vec4(aPoint, 0.0, 1.0);
}
