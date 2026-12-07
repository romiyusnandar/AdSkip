# 📺 YouTube Auto-Skip (AdSkip)

[![GitHub release (latest by date)](https://img.shields.io/github/v/release/romiyusnandar/AdSkip?style=for-the-badge&color=green)](https://github.com/romiyusnandar/AdSkip/releases/latest)
[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android)](https://github.com/romiyusnandar/AdSkip/releases)
[![Download APK](https://img.shields.io/badge/Download-Latest%20APK-orange?style=for-the-badge&logo=android)](https://github.com/romiyusnandar/AdSkip/releases/latest)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue?style=for-the-badge)](LICENSE)

**AdSkip (YouTube Auto-Skip)** adalah aplikasi Android ringan berbasis **Kotlin** dan **Jetpack Compose** dengan tampilan bergaya **iOS** untuk melewati iklan di **YouTube** dan **YouTube Music** secara otomatis menggunakan *Accessibility Service*. Cocok untuk kamu yang sering memutar musik atau video sambil bekerja tanpa ingin terganggu klik manual.

---

## 📱 Preview Aplikasi

<p align="center">
  <table>
    <tr>
      <td align="center"><b>Dashboard</b></td>
      <td align="center"><b>Statistik Harian</b></td>
      <td align="center"><b>Riwayat Mingguan</b></td>
    </tr>
    <tr>
      <td><img src="docs/screenshots/dashboard.png" alt="Dashboard AdSkip" width="250" /></td>
      <td><img src="docs/screenshots/stats_daily.png" alt="Statistik Harian AdSkip" width="250" /></td>
      <td><img src="docs/screenshots/stats_weekly.png" alt="Riwayat Mingguan AdSkip" width="250" /></td>
    </tr>
  </table>
</p>

---

## ✨ Fitur Utama

- **Auto-Skip YouTube & YouTube Music:** Otomatis mendeteksi dan menekan tombol *"Skip"* / *"Lewati Iklan"* di YouTube maupun YouTube Music (dilengkapi toggle terpisah dan tombol aksi cepat).
- **Auto-Scroll YouTube Shorts & Skip Iklan Shorts:** Otomatis swipe ke atas saat iklan Shorts (*Sponsored* / *Bersponsor*) muncul dan saat video Shorts selesai diputar (otomatis jeda saat membuka komentar/menu atau saat video di-pause).
- **Auto-Confirm "Masih Menonton?":** Secara otomatis mengonfirmasi dialog jeda *"Lanjutkan menonton?"* agar pemutaran tidak berhenti di tengah jalan.
- **Tampilan Bergaya iOS (Light & Dark Mode):** Desain bersih dengan *iOS Grouped Sections*, *Cupertino Switch*, *Segmented Control*, serta **iOS Glass Tab Bar** dengan animasi perpindahan halus.
- **Statistik Lengkap & Estimasi Waktu Dihemat:**
  - Ringkasan **Hari Ini** langsung di halaman Dashboard.
  - Tab **Statistik** khusus yang berisi rincian **Harian (7 Hari Terakhir)** dan **Riwayat Mingguan** lengkap dengan progress bar.
  - Menampilkan **Estimasi Waktu Dihemat** dari total iklan yang berhasil dilewati.
  - Opsi **Reset Riwayat** dengan dialog konfirmasi.
- **Pembaruan Otomatis & Cek Manual:** Mendukung *Auto Update* langsung dari GitHub Releases serta tombol **Cek Pembaruan** manual (dilengkapi fallback anti-rate-limit).
- **Kontrol Cepat via Notifikasi:** Layanan dapat dimatikan langsung dari notifikasi yang berjalan di background.

---

## 📥 Cara Instalasi

1. Download APK versi terbaru melalui tombol **Download Latest APK** di atas.
2. Install APK di smartphone Android kamu.
3. Aktifkan **Accessibility Service** untuk **AdSkip** di pengaturan HP (bisa langsung lewat kartu *Status Sistem* di dalam aplikasi).
4. Berikan izin **Notifications** agar status layanan tetap tampil di background.
5. Nyalakan toggle **Jalankan Layanan** (dan **YouTube Music** bila diperlukan), lalu buka YouTube dan nikmati tanpa gangguan klik manual!

---

## 📄 Lisensi

Proyek ini dilisensikan di bawah **Apache License 2.0** — lihat file [LICENSE](LICENSE) dan [NOTICE](NOTICE) untuk detail lengkapnya.
Kamu bebas menggunakan, memodifikasi, dan mendistribusikan ulang proyek ini dengan syarat menyertakan lisensi, mencantumkan credit (**Romi Yusnandar** / file `NOTICE`), serta mencatat perubahan yang dibuat.

---

Dibuat dengan ❤️ oleh **Romi Yusnandar**
