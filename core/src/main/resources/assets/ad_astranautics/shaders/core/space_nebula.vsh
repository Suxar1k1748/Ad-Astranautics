#version 150

in vec3 Position;

uniform mat4 CustomModelViewMat;
uniform mat4 CustomProjMat;

out vec3 dirRay;

void main() {
    dirRay = normalize(Position);
    gl_Position = CustomProjMat * CustomModelViewMat * vec4(Position, 1.0);
}
