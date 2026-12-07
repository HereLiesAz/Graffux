#include "include/ImageWarper.h"
#include <android/log.h>
#include <algorithm>
#include <cmath>
#include <glm/gtc/type_ptr.hpp>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "ImageWarper", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "ImageWarper", __VA_ARGS__)

static const char* kVertexShader =
    "#version 300 es\n"
    "layout(location = 0) in vec2 aPosition;\n"
    "layout(location = 1) in vec2 aTexCoord;\n"
    "out vec2 vTexCoord;\n"
    "void main() {\n"
    "    gl_Position = vec4(aPosition * 2.0 - 1.0, 0.0, 1.0);\n"
    "    vTexCoord = aTexCoord;\n"
    "}\n";

static const char* kFragmentShader =
    "#version 300 es\n"
    "precision highp float;\n"
    "uniform sampler2D uTexture;\n"
    "in vec2 vTexCoord;\n"
    "out vec4 oColor;\n"
    "void main() {\n"
    "    oColor = texture(uTexture, vTexCoord);\n"
    "}\n";

ImageWarper::ImageWarper() = default;

ImageWarper::~ImageWarper() {
    std::lock_guard<std::mutex> lock(mMutex);
    if (mProgram) glDeleteProgram(mProgram);
    if (mTextureId) glDeleteTextures(1, &mTextureId);
    if (mVboPos) glDeleteBuffers(1, &mVboPos);
    if (mVboTex) glDeleteBuffers(1, &mVboTex);
    if (mIbo) glDeleteBuffers(1, &mIbo);
    if (mFbo) glDeleteFramebuffers(1, &mFbo);
    if (mOffscreenTexture) glDeleteTextures(1, &mOffscreenTexture);
}

void ImageWarper::init() {
    std::lock_guard<std::mutex> lock(mMutex);
    if (mInitialized) return;
    // A shader that failed to compile or a program that failed to link leaves mInitialized false:
    // draw()/bakeToBitmap() then no-op / return false instead of rendering with program 0.
    mInitialized = initShaders();
}

bool ImageWarper::initShaders() {
    auto compileShader = [](GLenum type, const char* source) -> GLuint {
        GLuint s = glCreateShader(type);
        glShaderSource(s, 1, &source, nullptr);
        glCompileShader(s);
        GLint status;
        glGetShaderiv(s, GL_COMPILE_STATUS, &status);
        if (!status) {
            char buf[512];
            glGetShaderInfoLog(s, 512, nullptr, buf);
            LOGE("Shader compile error: %s", buf);
            return 0;
        }
        return s;
    };

    GLuint vs = compileShader(GL_VERTEX_SHADER, kVertexShader);
    GLuint fs = compileShader(GL_FRAGMENT_SHADER, kFragmentShader);
    mProgram = glCreateProgram();
    glAttachShader(mProgram, vs);
    glAttachShader(mProgram, fs);
    glLinkProgram(mProgram);
    glDeleteShader(vs);
    glDeleteShader(fs);
    GLint linked = GL_FALSE;
    glGetProgramiv(mProgram, GL_LINK_STATUS, &linked);
    if (!vs || !fs || !linked) {
        char buf[512];
        glGetProgramInfoLog(mProgram, 512, nullptr, buf);
        LOGE("Program link error (vs=%u fs=%u): %s", vs, fs, buf);
        glDeleteProgram(mProgram);
        mProgram = 0;
        return false;
    }

    glGenBuffers(1, &mVboPos);
    glGenBuffers(1, &mVboTex);
    glGenBuffers(1, &mIbo);

    // Initialize Grid
    mVertices.clear();
    mTexCoords.clear();
    mIndices.clear();

    for (int y = 0; y <= mGridDim; ++y) {
        float fy = (float)y / (float)mGridDim;
        for (int x = 0; x <= mGridDim; ++x) {
            float fx = (float)x / (float)mGridDim;
            mVertices.emplace_back(fx, fy);
            mTexCoords.emplace_back(fx, fy);
        }
    }

    for (int y = 0; y < mGridDim; ++y) {
        for (int x = 0; x < mGridDim; ++x) {
            int i = y * (mGridDim + 1) + x;
            mIndices.push_back(i);
            mIndices.push_back(i + 1);
            mIndices.push_back(i + (mGridDim + 1));
            mIndices.push_back(i + 1);
            mIndices.push_back(i + (mGridDim + 1) + 1);
            mIndices.push_back(i + (mGridDim + 1));
        }
    }

    glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, mIbo);
    glBufferData(GL_ELEMENT_ARRAY_BUFFER, (GLsizeiptr)(mIndices.size() * sizeof(uint32_t)), mIndices.data(), GL_STATIC_DRAW);

    glBindBuffer(GL_ARRAY_BUFFER, mVboTex);
    glBufferData(GL_ARRAY_BUFFER, (GLsizeiptr)(mTexCoords.size() * sizeof(glm::vec2)), mTexCoords.data(), GL_STATIC_DRAW);
    return true;
}

void ImageWarper::setSourceImage(const uint8_t* data, int width, int height) {
    std::lock_guard<std::mutex> lock(mMutex);
    mWidth = width;
    mHeight = height;

    if (!mTextureId) glGenTextures(1, &mTextureId);
    glBindTexture(GL_TEXTURE_2D, mTextureId);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

    // Setup FBO for baking
    if (!mFbo) glGenFramebuffers(1, &mFbo);
    if (!mOffscreenTexture) glGenTextures(1, &mOffscreenTexture);
    glBindTexture(GL_TEXTURE_2D, mOffscreenTexture);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);

    glBindFramebuffer(GL_FRAMEBUFFER, mFbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, mOffscreenTexture, 0);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);

    reset();
}

void ImageWarper::reset() {
    mVertices.clear();
    for (int y = 0; y <= mGridDim; ++y) {
        float fy = (float)y / mGridDim;
        for (int x = 0; x <= mGridDim; ++x) {
            float fx = (float)x / mGridDim;
            mVertices.push_back({fx, fy});
        }
    }
    mMeshDirty = true;
}

void ImageWarper::applyLiquify(const std::vector<glm::vec2>& stroke, float brushSize, float intensity) {
    std::lock_guard<std::mutex> lock(mMutex);
    if (mWidth == 0 || mHeight == 0) return;
    if (stroke.size() < 2) return;

    // Brush radius in bitmap pixels. Distances are measured in pixel space (below), not in the
    // per-axis normalized space, so the brush stays round on non-square bitmaps. The bbox extents
    // are per axis for the same reason.
    const float brushPx = brushSize;
    const float brushNormX = brushPx / mWidth;
    const float brushNormY = brushPx / mHeight;

    // We iterate through the stroke segment
    for (size_t s = 1; s < stroke.size(); ++s) {
        glm::vec2 p1 = stroke[s-1];
        glm::vec2 p2 = stroke[s];

        // Use p1 -> p2 as the displacement vector
        glm::vec2 delta = p2 - p1;
        float dist_moved = glm::length(delta);
        if (dist_moved < 1e-6f) continue;

        // Normalize stroke point and delta to [0, 1] relative to bitmap dimensions
        glm::vec2 p1_norm = {p1.x / mWidth, p1.y / mHeight};
        glm::vec2 delta_norm = {delta.x / mWidth, delta.y / mHeight};

        // Only vertices within the brush radius of p1 can ever be touched below, but scanning
        // every one of (mGridDim+1)^2 vertices to find them ran on every accepted touch-move
        // sample of a live Liquify drag (EditorViewModel.onStrokePoint), synchronously. mVertices
        // is indexed row-major from reset()'s (mGridDim+1)x(mGridDim+1) grid, so a vertex's
        // UNDEFORMED position is recoverable straight from its index (x/mGridDim, y/mGridDim) --
        // used here only to convert the brush's normalized bbox into an index range to visit,
        // not to test distance (that still uses each vertex's real, possibly-already-warped `v`
        // below, unchanged). Padded by 2x normBrushSize past the exact bbox so a vertex that has
        // already drifted from repeated warps earlier in the same stroke is still visited.
        float padX = brushNormX * 2.0f, padY = brushNormY * 2.0f;
        float xMin = p1_norm.x - brushNormX - padX, xMax = p1_norm.x + brushNormX + padX;
        float yMin = p1_norm.y - brushNormY - padY, yMax = p1_norm.y + brushNormY + padY;
        int xIdxMin = std::clamp(static_cast<int>(std::floor(xMin * mGridDim)), 0, mGridDim);
        int xIdxMax = std::clamp(static_cast<int>(std::ceil(xMax * mGridDim)), 0, mGridDim);
        int yIdxMin = std::clamp(static_cast<int>(std::floor(yMin * mGridDim)), 0, mGridDim);
        int yIdxMax = std::clamp(static_cast<int>(std::ceil(yMax * mGridDim)), 0, mGridDim);

        for (int gy = yIdxMin; gy <= yIdxMax; ++gy) {
            for (int gx = xIdxMin; gx <= xIdxMax; ++gx) {
                glm::vec2& v = mVertices[static_cast<size_t>(gy) * (mGridDim + 1) + gx];
                float d = glm::distance(glm::vec2(v.x * mWidth, v.y * mHeight), p1);
                if (d < brushPx) {
                    // Standard Liquify: push pixels along the brush movement vector
                    // Weight based on distance from brush center (Gaussian-like falloff)
                    float weight = 1.0f - (d / brushPx);
                    weight = weight * weight * (3.0f - 2.0f * weight); // Smoothstep

                    v += delta_norm * weight * intensity;
                }
            }
        }
    }

    mMeshDirty = true;
}


void ImageWarper::draw(int viewportWidth, int viewportHeight) {
    std::lock_guard<std::mutex> lock(mMutex);
    drawLocked(viewportWidth, viewportHeight);
}

void ImageWarper::drawLocked(int viewportWidth, int viewportHeight) {
    if (!mInitialized || !mTextureId) return;

    if (mMeshDirty) {
        glBindBuffer(GL_ARRAY_BUFFER, mVboPos);
        glBufferData(GL_ARRAY_BUFFER, (GLsizeiptr)(mVertices.size() * sizeof(glm::vec2)), mVertices.data(), GL_DYNAMIC_DRAW);
        mMeshDirty = false;
    }

    glViewport(0, 0, viewportWidth, viewportHeight);
    glUseProgram(mProgram);

    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, mTextureId);
    glUniform1i(glGetUniformLocation(mProgram, "uTexture"), 0);

    glEnableVertexAttribArray(0);
    glBindBuffer(GL_ARRAY_BUFFER, mVboPos);
    glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 0, nullptr);

    glEnableVertexAttribArray(1);
    glBindBuffer(GL_ARRAY_BUFFER, mVboTex);
    glVertexAttribPointer(1, 2, GL_FLOAT, GL_FALSE, 0, nullptr);

    glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, mIbo);
    glDrawElements(GL_TRIANGLES, (GLsizei)mIndices.size(), GL_UNSIGNED_INT, nullptr);

    glDisableVertexAttribArray(0);
    glDisableVertexAttribArray(1);
}

bool ImageWarper::bakeToBitmap(uint8_t* outData, int outWidth, int outHeight) {
    std::lock_guard<std::mutex> lock(mMutex);
    // mFbo/mOffscreenTexture existing only means setSourceImage() ran; it says nothing about
    // whether init() ever compiled the shader program drawLocked() below depends on. Without this,
    // a caller that never wired up init() (see LiquifyGlContext.kt) got a silent success: drawLocked
    // no-ops on `!mInitialized`, and glReadPixels then reads back whatever the never-rendered-to
    // FBO texture happens to contain (see its own glTexImage2D(..., nullptr) allocation above).
    if (!mInitialized || !mFbo || !mOffscreenTexture) return false;

    // glReadPixels below is sized off mWidth/mHeight, which is this (single, shared) instance's
    // *current* source image — not necessarily the one whose dimensions the caller's outData buffer
    // was allocated for. A caller that started a bake, then had another thread call
    // setSourceImage() with a larger image before this ran, would otherwise have glReadPixels write
    // past the end of outData. Refuse rather than trust the caller's buffer matches.
    if (outWidth != mWidth || outHeight != mHeight) {
        LOGE("bakeToBitmap: output buffer is %dx%d but the source image is %dx%d; refusing",
             outWidth, outHeight, mWidth, mHeight);
        return false;
    }

    glBindFramebuffer(GL_FRAMEBUFFER, mFbo);
    // drawLocked, not draw(): mMutex is already held and is non-recursive —
    // calling the public draw() here deadlocked the GL thread on bake.
    drawLocked(mWidth, mHeight);

    glReadPixels(0, 0, mWidth, mHeight, GL_RGBA, GL_UNSIGNED_BYTE, outData);

    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    return true;
}
