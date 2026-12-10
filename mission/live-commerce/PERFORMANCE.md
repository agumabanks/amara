# Performance, reliability and capacity gates

These are targets, not measurements. Phase1 measured idle/non-streaming Amara PSS≈96.4 MiB and RSS≈206.9 MiB on a4 GB-class TPS450M/Android11; Accessibility was unbound. No3 GB baseline or media soak has passed.

| Component | Acceptance target | Measurement |
|---|---|---|
| Android total Amara footprint | PSS<400 MiB across all Amara processes at every sampled point; no monotonic leak; report RSS/native/graphics separately | dumpsys meminfo each10 s plus peak native/graphics tracing; include TikTok/OS pressure on3 GB phone |
| Player | 720×1280,30 fps, <1% dropped frames per5 min; no black/flash transitions | frame/decoder traces + captured output, thermal scenarios |
| A/V | Absolute lip/audio error≤80 ms throughout6 h, including interruption/loop boundaries | audiovisual markers/speech alignment on receiver recording, sampled continuously by automated detector plus manual review |
| UI | No ANR; no IO/inference on Main; p95 frame time≤16.7 ms at60 Hz during settings/control interactions | Perfetto/StrictMode debug, FrameMetrics, include onboarding and live control |
| Catalogue | Cache query p95<50 ms; snapshot swap atomic; images/catalogue within24/16 MiB caps | realistic5000-product fixture, cold/warm/keyrotation/offline |
| API | Non-inference server p95<300 ms, p99<1 s under admitted peak, excluding upload/download wire time | regional load with auth/cache misses and DB contention |
| Chunk | Full30–45 s muxed logical chunk ready≤8 s target; first response fragment generation p95≤4 s | request ingress→object committed, include queue/TTS/lip-sync/encode/upload; cold and warm measured separately |
| Comment response | Visible comment appearance→audible response at receiver≤10 s; aim8 s | synchronized input/capture clocks, include observer/model/render/download/switch/platform latency; report p50/p95/p99/max and gaps |
| Component recovery | Restart eligible in-process component≤3 s; zero deadlocked stop requests | deterministic fault injection for parser/downloader/script/playback controller; actual encoder/process loss reported separately |
| Offline |90 s continuous local evergreen playback with Sanaa/model unreachable | block only Sanaa destinations; separate full uplink outage test expects interrupted remote media and bounded reconciliation |
| Battery/thermal | No OS critical thermal status; ≤10% capacity/h discharge target at fixed brightness, no charger; charging test separately | native thermal API where supported (API29+), battery temp fallback calibrated per device, ambient temperature logged |
| Telemetry |≤1 MiB metadata/h normal; bounded spool≤16 MiB, batched retries | actual network counters and server bytes, no rawframes/samples |
| Whole session |6 h on each certified profile, zero duplicate starts/posts, no wrong shop/link/price | existing-post regressions before/after, confirmed start/end, screen privacy/audio observation |

Latency planning envelope for a priority response: observer0.5 s, classify/script1 s, first render4 s, transfer0.75 s, next switch≤2 s leaves≤1.75 s for platform delivery within10 s. This is a feasibility budget, not a prediction; if measured platform delay alone consumes the margin, record the unmet SLA and do not declare success.

Thermal adaptation first lowers visual complexity/bitrate, then resolution to540×960 while preserving30 fps where possible. Dropping to24 fps is explicit degraded behavior and fails the original stable30 fps certificate; it is not silently accepted. Severe/critical thermal state winds down, with owner stop always available. Shared device pressure matters more than Amara's cap in isolation. Under400 MiB does not itself prove smoothness on3 GB hardware.

## Network and fleet arithmetic

At1.5 Mbps video +96 kbps audio, six hours downloads approximately4.31 GB of new generated media before retries; platform upload of similar bitrate costs another≈4.31 GB. These are decimal-byte estimates, not measured TikTok traffic. A90 s ready buffer at that rate is≈18 MB. Reused loops can reduce download but do not remove platform upload. Measure capture bitrate/data plans; the trader cannot be promised low cost without a budget.

Define Nregistered=100,000, concurrent fraction C, live nodes L=Nregistered×C. With35 s logical chunks, Q=L/35 chunks/s. At C=10%, Q≈286/s; at C=100%, Q≈2857/s. Measured GPU throughput g chunks/s and safe utilization u imply required workers≥ceil(Q/(g×u)), plus failure reserve. A generic realtime model is not enough for generating35 s in8 s. Fragment streaming changes response latency, not total compute demand.

Catalogue30 min refresh creates L/1800 requests/s before pagination, with jitter. Comment input admission≤1 batch/second/device and regional tenant fairness; process high-value unique comments within measured capacity, expose drop counts. Client status60 s and telemetry batches30 s with random jitter. At100k simultaneous nodes these rates require explicit partition/load testing. Phone download delivery for L=100k at1.596 Mbps is≈160 Gbps; same order platform-upload demand sits on trader networks. Size object/CDN egress and storage retention, price both GPU and bandwidth; fail admission before oversubscription creates dead air.

LC-25 must produce a cost sheet per live-hour, per node/day and at1%,10%,100% concurrency; hardware model, regions, tested concurrency, p95 queue time, throughput and failure reserve are required. No cost or quota is assumed available. No full network rollout until capacity/cost are accepted and supplied.
