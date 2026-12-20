# IRIDIS 组件（4.0.0 Beta2 起，components-4.0.1）

App 里「设置 › 组件下载」用的文件。每个文件是 gzip 压缩的 arm64-v8a 原生库，下载后校验压缩包和解压后的 SHA-256（写在 app/src/main/java/com/iris/localai/components/Components.kt）才会加载。

- litert/liblitertlm_jni.so.gz — LiteRT-LM 0.21.0（com.google.ai.edge.litertlm:litertlm-android，Apache-2.0）
- litert/libLiteRt.so.gz、litert/libLiteRtClGlAccelerator.so.gz — LiteRT 2.5.0（com.google.ai.edge.litert:litert-ynnpack / litert-gpu，Apache-2.0），LiteRT-LM 0.21 依赖
- voice/libsherpa-onnx-real.so.gz — sherpa-onnx 1.13.8 static-link onnxruntime（Apache-2.0 / MIT）
- npu/*.so.gz — llama.cpp ggml-hexagon（MIT），每台手机只下自己芯片那一代的 skel
