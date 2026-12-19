---
"evervault-android": patch
---

Stop adding metadata inside encrypted files. Before, the SDK put the encryption metadata before a file's contents, so a decrypted file started with 15 extra bytes.
