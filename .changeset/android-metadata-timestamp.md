---
"evervault-android": patch
---

Write the encryption timestamp in the metadata of encrypted values big-endian, as MessagePack defines a uint32. Before, the SDK wrote it little-endian, so the backend read a wrong time.
