# ZeroTrace Browser v1.1 (Android Native)

Browser Android super ringan berbasis mode **Anonim Penuh (Zero-Trace)** yang otomatis menghapus seluruh riwayat penjelajahan, cookie, cache, dan penyimpanan situs setiap kali aplikasi ditutup.

**Developer:** ARDY LASRO GANDA SIHOMBING

## Fitur Utama
- **Mode Anonim Otomatis + Tombol Sapu Bersih (1-Tap Burn):** Menghapus cookie, cache, WebStorage, dan history saat keluar dari aplikasi (`onTaskRemoved`) maupun sekali tekan ikon api di bar bawah.
- **Menu Tekan Lama Pintar (Smart Context Menu):** Tahan jari pada tautan, gambar, nomor telepon, email, atau lokasi untuk langsung mengunduh gambar ke folder Download, menyalin URL/teks tautan, membagikan, atau membuka di aplikasi lain.
- **Navigasi Satu Layar Tanpa Tab:** Tautan `target="_blank"` otomatis dibuka pada layar aktif dengan histori *Back* yang mulus, serta mendukung redirect ke aplikasi eksternal (`whatsapp://`, `intent://`, Play Store).
- **Video Fullscreen (Landscape & Portrait):** Mendukung pemutaran video layar penuh imersif dengan rotasi otomatis maupun tombol putar layar cepat.
- **AdBlock Bawaan Siap Pakai:** Memblokir ratusan domain iklan dan pelacak sejak awal pemasangan, lengkap dengan penghitung iklan terblokir dan sakelar jeda sementara.
- **Pilihan Mesin Pencari Instan:** Ganti antara **Google (`G`)** dan **DuckDuckGo (`DDG`)** langsung dari kolom pencarian.
- **Download Manager Terintegrasi:** Semua unduhan (termasuk tautan `blob:` dan `data:`) langsung tersimpan ke folder **Download** publik perangkat.

## Cara Build APK Otomatis via GitHub Actions
1. Ekstrak file ZIP ini dan *push* seluruh isinya ke repositori GitHub milikmu.
2. Buka tab **Actions** pada repositori GitHub tersebut.
3. Workflow **Build ZeroTrace Android APK** akan berjalan otomatis dan menghasilkan file APK siap instal pada bagian **Artifacts** (`ZeroTrace-Browser-v1.1-Debug-APK`).
