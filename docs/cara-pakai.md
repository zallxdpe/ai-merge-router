# Cara pakai AI Merge Router

Aplikasi ini menyatukan banyak provider AI gratis ke dalam satu aplikasi. Kamu isi
API key sekali di formulir aman, aplikasi menyimpannya terenkripsi, lalu router akan
memakai provider sesuai urutan yang kamu atur.

Empat tab: **Chat**, **Provider**, **Gambar**, **Info**.

---

## 1. Mengisi API key di formulir aman

1. Buka tab **Provider**. Di situ ada daftar 89 preset provider gratis.
2. Ketuk provider yang ingin dipakai, lalu isi **API key** di kolom yang tersedia.
3. Ketuk **Simpan**. Selesai, key langsung siap dipakai router.

Cara key kamu disimpan dan dijaga:

- Enkripsi **AES-256-GCM**, kuncinya dibuat dan disimpan di dalam **Android Keystore**
  perangkat. Kunci enkripsi itu sendiri tidak pernah ada di disk.
- Ciphertext disimpan di private storage aplikasi (`filesDir/keys.vault`) sebagai
  `[12 byte IV][ciphertext+tag]`.
- Key **tidak pernah ditampilkan lagi** di layar setelah disimpan (hanya status
  "terisi"/"kosong"), **tidak pernah ditulis ke Logcat** atau notifikasi, dan
  **tidak pernah dikirim ke server mana pun** selain langsung ke provider yang kamu
  pilih.
- Backup dimatikan (`allowBackup=false`), jadi key tidak ikut tersalin ke cloud backup.

> Aturan penting: **jangan pernah menempelkan API key ke chat, catatan publik, atau
> percakapan dengan siapa pun** (termasuk asisten). Masukkan key hanya lewat formulir
> di dalam aplikasi, karena hanya jalur itu yang terenkripsi dan tidak bocor ke log.

## 2. Mengatur urutan provider

Router mencoba provider dari atas ke bawah. Taruh provider yang paling kamu andalkan
di urutan atas.

- Aktifkan/nonaktifkan provider dengan tombol sakelar di kartu provider.
- Geser (drag) kartu untuk mengubah urutan, atau pakai tombol naik/turun.
- Provider dengan tanda "butuh adapter" perlu setup tambahan sebelum bisa dipakai
  (lihat catatan pada kartunya).
- Tombol **Tes** untuk mengecek satu provider tanpa harus mengirim chat.

Tips urutan: taruh model besar/kuat di atas untuk kualitas, dan taruh beberapa
provider kecil di bawah sebagai cadangan. Karena cooldown bersifat persisten, provider
yang sedang kena limit otomatis dilewati sampai masa cooldown-nya habis.

## 3. Cara kerja router failover

Saat kamu mengirim pesan, router mengirim permintaan ke provider pertama yang aktif
dan siap. Kalau gagal, ia menangani penyebabnya lalu pindah ke provider berikutnya.
Semua kejadian masuk ke catatan (log) yang bisa kamu lihat di tab **Provider**.

Penanganan per jenis kegagalan:

| Kondisi | Tindakan router |
|---------|-----------------|
| **429** rate limit, `Retry-After` ≤ 5 detik | Backoff lalu ulangi provider yang sama (maksimal 3x) |
| **429** rate limit berat / tanpa Retry-After singkat | Cooldown provider (minimal 60 detik, maks 15 menit), lanjut ke provider berikutnya |
| **401 / 403** key ditolak | Key dianggap tidak valid, cooldown panjang **30 menit**, lanjut ke berikutnya |
| **402** butuh kredit | Cooldown **6 jam**, lanjut ke berikutnya |
| Pesan kuota habis | Terdeteksi dari kata kunci (quota, credit, balance, exceeded, depleted, dll) → cooldown **1 jam** |
| **404** model/endpoint tidak cocok | Cooldown **5 menit**, lanjut ke berikutnya |
| **5xx** error server provider | Cooldown **45 detik**, lanjut ke berikutnya |
| **Timeout** menunggu balasan | Cooldown **30 detik**, lanjut ke berikutnya |
| **Host tidak resolve / koneksi putus** | Cooldown 30–60 detik, lanjut ke berikutnya |
| **400** permintaan ditolak | Cooldown 2 menit, lanjut ke berikutnya |

**Backoff bertingkat:** saat mencoba ulang provider yang sama, jeda naik bertahap
sekitar 700 ms → 1400 ms → 2800 ms → 5600 ms (ditambah jitter acak kecil, dibatasi
maksimal 8 detik), supaya tidak menghantam provider berturut-turut.

**Cooldown persisten:** masa cooldown disimpan di `SharedPreferences`, jadi provider
yang sedang kena limit tetap dilewati **walau aplikasi sudah ditutup dan dibuka ulang**.
Setelah waktunya habis, provider otomatis dipakai lagi.

Kalau jawaban sudah mulai mengalir lalu provider terputus di tengah jalan, router
memberi tahu dan lanjut ke provider berikutnya untuk melanjutkan jawaban.

Kalau semua provider gagal, kamu akan melihat ringkasan error: berapa provider yang
nonaktif, berapa yang aktif tapi belum diisi key, dan berapa yang masih butuh adapter.

## 4. Daftar 89 preset provider gratis

Semua preset dimuat dari snapshot data repo referensi `awesome-free-ai-apis`
(versi data 2026-12-18). Total **89 provider**:

- **32** free tier permanen
- **29** kredit berkala (renewable)
- **28** trial sekali pakai

Dari jumlah itu: **84** OpenAI-compatible, **10** Anthropic-compatible, dan **5**
butuh adapter. Total ada **458 model** tercatat (termasuk model gambar dan video).

### Free tier permanen (32 provider)

| # | Provider | API | Key |
|---|----------|-----|-----|
| 1 | Agnes AI | openai | wajib |
| 2 | AI Horde (OpenAI-compatible front) | openai | opsional |
| 3 | Aion Labs | openai | wajib |
| 4 | BlockRun | openai | opsional |
| 5 | Cloudflare Workers AI | openai | wajib |
| 6 | Cohere | openai | wajib |
| 7 | FreeInference | both | wajib |
| 8 | Google AI Studio | openai | wajib |
| 9 | Groq | openai | wajib |
| 10 | iFlytek Spark Lite | openai | wajib |
| 11 | Kado | openai | wajib |
| 12 | Kilo AI Gateway | openai | wajib |
| 13 | KRAFTON Raon | openai | wajib |
| 14 | LLM.kiwi | openai | wajib |
| 15 | Logfare | both | wajib |
| 16 | Merkium | openai | wajib |
| 17 | Mixlayer | openai | wajib |
| 18 | ModelScope | openai | wajib |
| 19 | NLP Cloud | openai | wajib |
| 20 | Nous Portal | openai | wajib |
| 21 | NovAI | openai | wajib |
| 22 | NVIDIA NIM | openai | wajib |
| 23 | OpenTyphoon (Typhoon API) | openai | wajib |
| 24 | OVH AI Endpoints | openai | wajib |
| 25 | Plugsky | openai | wajib |
| 26 | Pollinations.ai | openai | wajib |
| 27 | Routeway | openai | wajib |
| 28 | SEA-LION API | openai | wajib |
| 29 | SenseNova (SenseTime) | openai | wajib |
| 30 | SiliconFlow | openai | wajib |
| 31 | Z.AI (GLM) | both | wajib |
| 32 | Zhipu BigModel (China) | openai | wajib |

### Kredit berkala (renewable) (29 provider)

| # | Provider | API | Key |
|---|----------|-----|-----|
| 33 | AIHubMix (free models) | both | wajib |
| 34 | AMD Radeon Cloud (Token Factory) | openai | wajib |
| 35 | AnyAPI | openai | wajib |
| 36 | AxForge | openai | wajib |
| 37 | BazaarLink | openai | wajib |
| 38 | BeatAPI | openai | wajib |
| 39 | Bytez | openai | wajib |
| 40 | CheapLLM | openai | wajib |
| 41 | Gonka Broker | both | wajib |
| 42 | Hanzo AI | openai | wajib |
| 43 | IBM watsonx.ai (Lite plan) | adapter | wajib +adapter |
| 44 | Inferbase | openai | wajib |
| 45 | Inpherio | openai | wajib |
| 46 | Kiosapi.id | openai | wajib |
| 47 | LLMTR | openai | wajib |
| 48 | MegaNova AI | openai | wajib |
| 49 | Moark (Gitee AI) | both | wajib |
| 50 | Modal | adapter | wajib +adapter |
| 51 | Munito AI | both | wajib |
| 52 | OpenRouter | both | wajib |
| 53 | OrcaRouter | openai | wajib |
| 54 | Requesty | openai | wajib |
| 55 | Runcrate (free inference) | openai | wajib |
| 56 | Sail Research | openai | wajib |
| 57 | SimpleLLM | openai | wajib |
| 58 | Synap | openai | wajib |
| 59 | Token Harbor | both | wajib |
| 60 | Vercel AI Gateway | openai | wajib |
| 61 | Zro (MoonMath) | openai | wajib |

### Trial sekali pakai (28 provider)

| # | Provider | API | Key |
|---|----------|-----|-----|
| 62 | AMD Token Lab | openai | wajib |
| 63 | Baichuan AI | openai | wajib |
| 64 | Baseten | openai | wajib |
| 65 | BF16 | openai | wajib |
| 66 | Cerebras | openai | wajib |
| 67 | Cerebrium | adapter | wajib +adapter |
| 68 | Dahl Inference | openai | wajib |
| 69 | Fireworks AI | openai | wajib |
| 70 | Friendli AI | openai | wajib |
| 71 | Google Vertex AI express mode (Gemini Enterprise Agent Platform) | adapter | wajib +adapter |
| 72 | HPC-AI Model APIs | openai | wajib |
| 73 | Hyperbolic | openai | wajib |
| 74 | Inception Labs | openai | wajib |
| 75 | Jina AI (Embeddings / Reader API) | openai | wajib |
| 76 | Mixedbread | openai | wajib |
| 77 | Novita AI | openai | wajib |
| 78 | Qwen (Alibaba) | openai | wajib |
| 79 | Regolo.ai | openai | wajib |
| 80 | Replicate | adapter | wajib +adapter |
| 81 | Sarvam AI | openai | wajib |
| 82 | Scaleway Generative APIs | openai | wajib |
| 83 | Tencent Cloud TokenHub | openai | wajib |
| 84 | UncensoredLabs | openai | wajib |
| 85 | Upstage | openai | wajib |
| 86 | VLM Run Gateway | openai | wajib |
| 87 | Volcengine Ark (ByteDance Doubao) | openai | wajib |
| 88 | Voyage AI (embeddings & rerankers) | openai | wajib |
| 89 | Wallaby | both | wajib |

## 5. 100 slot key manual

Di atas 89 preset, kamu bisa menambahkan sampai **100 slot key manual** untuk provider
apa pun yang OpenAI-compatible atau Anthropic-compatible (termasuk endpoint lokal
seperti Ollama / LM Studio).

- Tombol **Tambah slot** menambah satu slot; ada juga tombol **+5 slot** dan **+10 slot**.
- Nama dan base URL boleh dikosongkan dulu, lalu diisi lewat formulir aman.
- Hitungan "x/100 slot" menunjukkan berapa slot manual yang sudah terpakai.
- Slot manual memakai vault yang sama (AES-256-GCM), jadi perlakuannya sama seperti
  key preset.

## 6. Catatan ABI

AI Merge Router tidak memuat kode native sendiri (HTTP stack memakai OkHttp yang murni
Java/Kotlin). Satu-satunya file native di APK adalah `libandroidx.graphics.path.so`
milik AndroidX, dan file itu ikut terpaket untuk **kedua ABI**:

```
lib/armeabi-v7a/libandroidx.graphics.path.so
lib/arm64-v8a/libandroidx.graphics.path.so
```

Artinya **satu APK universal** bisa dipasang di perangkat 32-bit (armeabi-v7a) maupun
64-bit (arm64-v8a), tanpa native lib yang mengunci satu arsitektur saja.
