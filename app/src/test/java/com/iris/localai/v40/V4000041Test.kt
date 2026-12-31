package com.iris.localai.v40

import com.iris.localai.data.DownloadSource
import com.iris.localai.data.DownloadSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** 4.0.0 Beta7 第2包（4000041）：生图模型走魔搭。 */
class V4000041Test {
    @Test fun imageModelsHaveModelScope() {
        val repos = listOf("second-state/stable-diffusion-v1-5-GGUF", "leejet/FLUX.2-klein-4B-GGUF", "Comfy-Org/Flux-2-Klein-4B",
            "black-forest-labs/FLUX.2-klein-4b-fp8", "leejet/Z-Image-Turbo-GGUF", "Comfy-Org/Z-Image-Turbo", "Kijai/Z-Image_comfy_fp8_scaled")
        repos.forEach { assertNotNull(it, DownloadSources.modelScopeFor(it)) }
        val u = "https://huggingface.co/leejet/FLUX.2-klein-4B-GGUF/resolve/3b1f5a9dc3abb32238b053aeb3d823c30afdacbd/flux-2-klein-4b-Q4_0.gguf"
        assertEquals("https://www.modelscope.cn/models/leejet/FLUX.2-klein-4B-GGUF/resolve/master/flux-2-klein-4b-Q4_0.gguf",
            DownloadSources.urlOn(DownloadSource.MODELSCOPE, u))
    }
}
