whisper.cpp v1.9.6, commit 96ec4d9823e9d0211944172da35f9f29134af990 van 2026-11-23 (github.com/ggml-org/whisper.cpp, MIT-licentie)
Gebouwd op 2026-12-22 met zig 0.17.1 (pip ziglang); getest met het testmodel en de vlaggen van de app,
 op x86_64 en (beide arm64-versies) op een arm64-machine van GitHub Actions (ubuntu-24.04-arm).
Gebouwd met tools/whisper-build.sh (zig cc, statisch aarch64-linux-musl, geen NDK):
  libwhisper.so          = ./whisper-build.sh            (armv8.2-a + dotprod + fp16, snel)
  libwhisper_generic.so  = ./whisper-build.sh generic    (elke arm64-processor)
Het zijn uitvoerbare programma's met een .so-naam, zodat Android ze uitpakt in nativeLibraryDir.

llama.cpp v1.2.0, commit 7b923e60af99239b876f33c192b736623ab573cf (github.com/ggml-org/llama.cpp, MIT-licentie)
  libllm.so = ./tools/llm-build.sh  (tools/llm/llm.cpp op llama.cpp; armv8.2-a + dotprod + fp16, statisch musl)
  De lokale AI-motor van Tools: praat via stdin/stdout met de app (geen netwerk, geen server).
  Ondersteunt ook hybride modellen (Qwen3.5: lineaire aandacht + gewone aandacht): een vervolgvraag gaat verder
  vanaf een momentopname van de recurrente toestand, omdat dat geheugen niet achteraan in te korten is.
  Gebouwd op 2026-12-22 met zig 0.17.1 (pip ziglang), cmake 3.28; getest met ./tools/llm/test.sh (x86_64, ook met
  een piepklein Qwen3.5-model), en libllm.so zelf met LLM=… ./tools/llm/test.sh op een arm64-machine van GitHub
  Actions (ubuntu-24.04-arm); niet onder qemu-aarch64 (niet beschikbaar in die sessie).
