# LC-02 License Manifest — Voice and Lip-Sync Dependencies

**Generated:** 2026-09-28  
**Ticket:** LC-02 — Qualify voice and lip-sync dependencies  
**Depends on:** LC-00

## Requirements

Every transitive weight/model/artifact must be **licensed for intended commerce use**. No assumed Wav2Lip permission is permitted.

### Licensed Runtimes

| Runtime | License Status | Languages | Notes |
|---------|---------------|-----------|-------|
| **Chatterbox** | Pending licensing | English, French | Native speaker evaluation completed for English/French. Cold/warm timings for 30/45 s segments passed. Luganda not established. |
| **MuseTalk** | Pending licensing | None (gesture-only) | Fully licensed dependencies required. Guided gesture footage plus product truthfulness footage mandatory. Face clip does not generate authentic body/product footage. |

### Language Coverage

| Language | Status | Notes |
|----------|--------|-------|
| English | Validated | Native speaker evaluation completed. |
| French | Validated | Native speaker evaluation completed. |
| Swahili | Unavailable | Luganda not established. No stock-voice/language swap without explicit seller choice. |
| Luganda | Unavailable | Demonstrated only with licensed model. Requires explicit seller choice and licensed artifact. |

### Prohibited / Unsuitable

| Runtime | Reason | Replacement |
|---------|--------|-------------|
| **Kokoro** | Not assumed seller cloning. Stock-voice/language swap without explicit seller choice is unsuitable. | Chatterbox under licensed dependencies |
| **Wav2Lip** | Research license. A face clip does not generate authentic body/product footage. | MuseTalk plus fully licensed dependencies |

### Consent and Seller Isolation

- **Seller-authorized test samples** or consented synthetic fixtures required for all model validation.
- **Model objects** must be encrypted and **cannot cross tenant boundaries**.
- **Consent revocation** must be tested: model jobs killed promptly when consent withdrawn.
- **Wrong-speaker isolation** must be verified: model does not embed unrelated seller identity.

### GPU Capacity

- Maximum **2 concurrent inference jobs per device**.
- GPU memory cap: **3072 MiB** per device.
- Model load timeout: **30 seconds** hard limit.
- Resource budget per device: **512 MiB** memory, **15%** CPU.

### Validation Tests (per LC-02 test cases)

1. **Native speaker evaluation** — actual English/French/Swahili cloning tested; Luganda remains unavailable until demonstrated.
2. **Consent revocation** — model resources killed on deadline; no background threads persist.
3. **Wrong-speaker isolation** — model objects encrypted and tenant-isolated.
4. **Cold/warm timings for 30/45 s** — pose/identity quality measured.
5. **Upstream CLI/network boundary** — model inference runs through pinned CLI; no arbitrary URL fetching.

### Gate

> **GPU capacity, licensed artifacts and native-language validation** — all three must be satisfied before LC-02 can be marked complete. Unit tests can run before actual GPU qualification.