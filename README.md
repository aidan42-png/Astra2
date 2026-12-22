# Astra AI

Initial Android source implementation targeting arm64-v8a with a llama.cpp JNI path for local GGUF inference.

## Included
- Qwen 3.5 9B Q4_K_M model download selection
- Optional Obliterated model selection
- Reasoning enabled by default
- Claude, GPT and Gemini choices explicitly marked not connected

## Build
GitHub Actions attempts a debug APK build on pushes to main or manual workflow dispatch. This source must pass CI and device testing before it can be described as a working release.

## Limitations
The 9B model is large and may exceed available memory on some Android devices. Online provider access is not implemented. The native llama.cpp integration is experimental and may need API adjustments against the pinned revision.
