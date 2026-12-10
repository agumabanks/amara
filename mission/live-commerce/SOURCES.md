# Research sources and bounded conclusions

Checked 2026-09-27; Android capture, foreground-service and YouTube mobile documentation rechecked 2026-09-28. These are primary documentation sources. Repository main branches and service policies change: LC-01/LC-02 must capture exact versions, weights, licenses and account evidence before enabling production. Source text is paraphrased; none of the performance statements below is a Sanaa measurement.

| ID | Source | Conclusion used in this plan |
|---|---|---|
| S01 | [AOSP camera HAL](https://source.android.com/docs/core/camera/camera3_requests_hal) | Camera providers live below the ordinary application API. The stock Android virtual-camera requirement cannot be fulfilled by Camera2/SurfaceTexture alone. |
| S02 | [Android audio capture](https://developer.android.com/media/platform/av-capture) and [input sharing](https://developer.android.com/media/platform/sharing-audio-input) | Playback capture is permission-gated capture, not cross-app microphone replacement. |
| S03 | [Chatterbox upstream](https://github.com/resemble-ai/chatterbox) | Candidate self-hosted voice-cloning runtime. The inspected repository describes MIT licensing and lists English, French and Swahili; Luganda is absent. Marketing lists differ, so test the actual pinned checkpoint/configuration rather than assuming every release has identical language coverage. |
| S04 | [MuseTalk upstream](https://github.com/TMElyralab/MuseTalk) | Candidate lip-sync runtime. Upstream permits commercial use of its code/model but requires respecting dependency licenses. It reports realtime-class results on particular GPUs, which do not prove generating a 45-second result within eight seconds. It also documents facial detail/jitter limitations. Complete artifact licensing and product testing remain gates. |
| S05 | [Wav2Lip upstream](https://github.com/Rudrabha/Wav2Lip) | Research-release commercial restrictions make it unsuitable as an assumed commerce dependency. It is not selected. |
| S06 | [Kokoro upstream](https://github.com/hexgrad/kokoro) | Supplied-voice TTS does not establish the requested seller voice enrollment; it is not selected for cloning. |
| S09 | [TikTok Shop US AIGC requirements, 2026-09-02](https://seller-us.tiktok.com/university/essay?knowledge_id=491489038501663&lang=en) | US guidance allows responsible AIGC with disclosure and accurate representation; it is not blanket approval for unattended looping avatar commerce. Applicability to Uganda/DRC and each on-device mode must be established separately. |
| S10 | [TikTok Shop US prerecorded LIVE guidance](https://seller-us.tiktok.com/university/essay?knowledge_id=565946717964075) | Prerecorded LIVE restrictions are a separate issue from general AIGC permission. Resolve current applicable rules for the actual market/account; do not infer a worldwide prohibition or permission from US documents. |
| S11 | [Groq API](https://console.groq.com/docs/api-reference) | Keep conversation/session history in Sanaa storage. Completion streaming is not a persistent provider-owned live session. |
| S12 | [Android foreground-service timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout) | Do not reuse a perpetual dataSync service as a universal media architecture. The candidate native player requires a correctly typed mediaPlayback foreground service; this does not grant capture or background-start privileges. |
| S13 | [Samsung battery optimization](https://www.samsung.com/us/support/galaxy-battery/optimization/) and [app management](https://developer.samsung.com/mobile/app-management.html) | Never-sleeping/app-management controls exist, with version-specific menus. A per-build device certificate is still required. |
| S14 | [OPPO Phone Manager](https://support.oppo.com/co/answer/?aid=neu119) | OPPO exposes startup/background controls that vary by ColorOS. Use standard settings fallback and observed state. |
| S15 | [Carlcare, official Transsion service](https://service.carlcare.com/CarlcareManager/discover/findH5PostDetailsById?appVersion=V5.9.5&mcc=452&postId=77308&postUId=444) | Manufacturer support identity is documented; this page does not certify exact Tecno/Infinix exemption menus. Those remain device-runbook capture tasks. |
| S16 | [Node releases](https://nodejs.org/en/about/previous-releases), [Fastify support](https://fastify.dev/docs/latest/Reference/LTS/), [NATS consumers](https://docs.nats.io/learn/jetstream/pull-consumers) | Use a supported, locked runtime/framework set and durable acknowledged consumers. Framework support and delivery semantics still require integration tests. |

No seller samples were uploaded, models downloaded/executed, subscriptions purchased or public broadcasts attempted during research. No live-provider credentials were discovered or tested. The absence of those tests is recorded in BLOCKERS.md rather than converted into a successful verification claim.

| Additional primary source | Bounded conclusion |
|---|---|
| [YouTube mobile LIVE](https://support.google.com/youtube/answer/9228390?hl=en) | Documents Android mobile screencast. This is not evidence of TikTok mode availability or safe comment/internal-audio behavior. |
| [Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types) | Select the type matching actual playback; test target-SDK permissions and background-start restrictions. |

TikTok native screen-sharing with internal audio, private-screen protection, simultaneous accessible comments and unattended subsequent starts was not established by primary documentation in this research. The installed UI/account/device test is mandatory. No desktop LIVE Studio page is treated as proof of phone-only capability.
