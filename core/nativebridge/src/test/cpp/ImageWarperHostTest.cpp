// FILE: core/nativebridge/src/test/cpp/ImageWarperHostTest.cpp
//
// Host (x86, no GPU) regression tests for ImageWarper's pure logic. All GL entry points are stubbed
// here; the class is compiled with -Dprivate=public so the test can read the warped mesh.
// Run: scripts/ci/run-native-host-tests.sh
//
// Covers (GLEE slice 2):
//   - the Liquify brush is round on a non-square bitmap (it used to be elliptical: reach was
//     brushSize px along the long axis and brushSize * short/long px along the short one);
//   - a shader compile or program link failure leaves the warper uninitialized, so
//     bakeToBitmap() reports false instead of "succeeding" with garbage.
#include <cassert>
#include <cmath>
#include <cstdio>
#include <vector>
#include "include/ImageWarper.h"

static GLint gShaderOk = GL_TRUE;
static GLint gLinkOk = GL_TRUE;
static GLuint gNext = 1;

extern "C" {
GLuint glCreateShader(GLenum) { return gNext++; }
GLuint glCreateProgram() { return gNext++; }
void glShaderSource(GLuint, GLsizei, const GLchar* const*, const GLint*) {}
void glCompileShader(GLuint) {}
void glGetShaderiv(GLuint, GLenum, GLint* p) { *p = gShaderOk; }
void glGetShaderInfoLog(GLuint, GLsizei, GLsizei*, GLchar* b) { b[0] = 0; }
void glGetProgramiv(GLuint, GLenum, GLint* p) { *p = gLinkOk; }
void glGetProgramInfoLog(GLuint, GLsizei, GLsizei*, GLchar* b) { b[0] = 0; }
void glAttachShader(GLuint, GLuint) {}
void glLinkProgram(GLuint) {}
void glDeleteShader(GLuint) {}
void glDeleteProgram(GLuint) {}
void glGenBuffers(GLsizei n, GLuint* b) { for (GLsizei i = 0; i < n; ++i) b[i] = gNext++; }
void glGenTextures(GLsizei n, GLuint* b) { for (GLsizei i = 0; i < n; ++i) b[i] = gNext++; }
void glGenFramebuffers(GLsizei n, GLuint* b) { for (GLsizei i = 0; i < n; ++i) b[i] = gNext++; }
void glDeleteBuffers(GLsizei, const GLuint*) {}
void glDeleteTextures(GLsizei, const GLuint*) {}
void glDeleteFramebuffers(GLsizei, const GLuint*) {}
void glBindBuffer(GLenum, GLuint) {}
void glBindTexture(GLenum, GLuint) {}
void glBindFramebuffer(GLenum, GLuint) {}
void glBufferData(GLenum, GLsizeiptr, const void*, GLenum) {}
void glTexImage2D(GLenum, GLint, GLint, GLsizei, GLsizei, GLint, GLenum, GLenum, const void*) {}
void glTexParameteri(GLenum, GLenum, GLint) {}
void glFramebufferTexture2D(GLenum, GLenum, GLenum, GLuint, GLint) {}
void glActiveTexture(GLenum) {}
void glUseProgram(GLuint) {}
void glUniform1i(GLint, GLint) {}
GLint glGetUniformLocation(GLuint, const GLchar*) { return 0; }
void glViewport(GLint, GLint, GLsizei, GLsizei) {}
void glEnableVertexAttribArray(GLuint) {}
void glDisableVertexAttribArray(GLuint) {}
void glVertexAttribPointer(GLuint, GLint, GLenum, GLboolean, GLsizei, const void*) {}
void glDrawElements(GLenum, GLsizei, GLenum, const void*) {}
void glReadPixels(GLint, GLint, GLsizei, GLsizei, GLenum, GLenum, void*) {}
}

static void testBrushIsRoundOnNonSquareBitmap() {
    const int W = 2000, H = 1000;
    const float brush = 300.0f;
    ImageWarper w;
    w.init();
    std::vector<uint8_t> px(4);
    w.setSourceImage(px.data(), W, H);  // texture upload is stubbed; only dims matter
    const std::vector<glm::vec2> before = w.mVertices;
    w.applyLiquify({{1000.0f, 500.0f}, {1010.0f, 500.0f}}, brush, 1.0f);

    float reachX = 0, reachY = 0;
    for (size_t i = 0; i < before.size(); ++i) {
        if (before[i] == w.mVertices[i]) continue;
        const float dx = std::fabs(before[i].x * W - 1000.0f);
        const float dy = std::fabs(before[i].y * H - 500.0f);
        assert(std::hypot(dx, dy) < brush);  // never outside the pixel-space radius
        reachX = std::fmax(reachX, dx);
        reachY = std::fmax(reachY, dy);
    }
    // Grid spacing is W/64 = 31 px horizontally and H/64 = 16 px vertically; both axes must reach
    // (almost) the full radius. The old elliptical brush reached only ~150 px vertically.
    assert(reachX > brush - 2 * (W / 64.0f));
    assert(reachY > brush - 2 * (H / 64.0f));
    std::printf("ok brush round: reachX=%.0f reachY=%.0f of %.0f\n", reachX, reachY, brush);
}

static void testShaderFailureLeavesUninitialized() {
    for (int mode = 0; mode < 2; ++mode) {
        gShaderOk = mode == 0 ? GL_FALSE : GL_TRUE;
        gLinkOk = mode == 1 ? GL_FALSE : GL_TRUE;
        ImageWarper w;
        w.init();
        assert(!w.mInitialized);
        std::vector<uint8_t> px(4), out(4);
        w.setSourceImage(px.data(), 1, 1);
        assert(!w.bakeToBitmap(out.data(), 1, 1));
        std::printf("ok init failure (%s) leaves warper uninitialized\n", mode == 0 ? "compile" : "link");
    }
    gShaderOk = gLinkOk = GL_TRUE;
    ImageWarper ok;
    ok.init();
    assert(ok.mInitialized);
}

int main() {
    testBrushIsRoundOnNonSquareBitmap();
    testShaderFailureLeavesUninitialized();
    std::puts("ImageWarperHostTest: all passed");
    return 0;
}
