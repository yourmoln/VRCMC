# Speech detection fixture

`speech.wav` was synthesized locally with Windows SAPI and Microsoft Zira Desktop at 16 kHz, mono PCM16 for this project's tests. It contains no captured user audio.

Text: “Testing speech detection. Only spoken words should be translated.”

`speech-zh.wav` was synthesized the same way using Microsoft Huihui Desktop. Text: “这是语音识别测试，静音时不识别。”

The service smoke test is explicitly enabled with `VRCMC_LISTENING_API_SMOKE=1`; it uses the locally configured ASR/translation services and sends only this known fixture. Hardware loopback tests require `VRCMC_LOOPBACK_SMOKE=1` and play the English fixture locally. Normal tests use the actual VAD model with fake service functions and never access cloud services.

Set `VRCMC_DOUBAO_ASR_KEY` to opt into the Doubao Realtime test. It streams the Chinese fixture with two speech hints through local voice detection and records preview and final timings. Add `VRCMC_DOUBAO_QUIET=1` to lower the volume and check soft word boundaries with a 0.003 RMS gate. Set `VRCMC_DOUBAO_MT_KEY` to opt into the separate machine translation test, which translates “你好” into English and requires `volc.speech.mt`. Both tests can incur charges. Leave the variables unset for offline tests.

`greeting-zh.wav` uses Microsoft Huihui Desktop to synthesize “晚上好呀千绝” at 16 kHz, mono PCM16. It checks that the original samples and the complete endpoint window reach ASR. To test the final name with the default Doubao model (Seed-ASR 2.5) and a speech hint, use `VRCMC_DOUBAO_GREETING=1` together with `VRCMC_DOUBAO_ASR_KEY`. Set `VRCMC_DOUBAO_ASR_MODEL=SEED_2_0` to run the same test with the previous model.

Set `VRCMC_DOUBAO_GREETING=soft` with the ASR key to test a quiet ending on the same fixture. The test lowers the level of the greeting, fades the final name further, and adds a 180 ms gap and low background hum. The offline tests compare the original PCM with the stream and WAV outputs, including the pause after the name.

`VRCMC_DOUBAO_ALWAYS=1` adds a one-second pause to the Doubao fixture and checks that the resumed speech belongs to the same message in Always interpret mode.

`VRCMC_QUIET_LOCAL_TEST=1` sends the same attenuated Chinese fixture through microphone detection and the locally cached test models under `build/{sensevoice,funasr,qwen3-asr}-test`. It does not download models or send audio to the network.

`VRCMC_SENSE_VOICE_INTEGRATION_TEST=1` enables the cached SenseVoice INT8 integration test. It verifies the Chinese fixture and does not read API credentials or upload audio.

`VRCMC_FUN_ASR_INTEGRATION_TEST=1` enables the cached Fun-ASR-Nano INT8 integration test against its official Chinese sample.

`VRCMC_QWEN3_ASR_INTEGRATION_TEST=1` enables the cached Qwen3-ASR 0.6B INT8 integration tests. They run the official Chinese sample, verify switching between Qwen3-ASR and SenseVoice in one process, and never read API credentials or upload audio.
