#version 150

in vec3 Position;

uniform mat4 CustomModelViewMat;
uniform mat4 CustomProjMat;

out vec3 viewRay;

void main() {
    viewRay = normalize(Position);
    gl_Position = CustomProjMat * CustomModelViewMat * vec4(Position, 1.0);
}

