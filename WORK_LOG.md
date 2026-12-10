# Work Log — Servis HP & POS

Catatan kronologis setiap pekerjaan yang telah selesai dikerjakan pada proyek **Servis HP & POS**.

---

## 2026-12-10

### [WL-011] Tracking Servis Online dengan QR Code & Barcode Pelanggan
- **Permintaan**: Tambahkan tracking servis online dengan barcode untuk pelanggan.
- **Ringkasan Perubahan**:
  - Membuat generator **QR Code** (ISO/IEC 18004, Byte mode ECC M) dan **Barcode 1D Code-128** (ISO/IEC 15417) secara natif di `BarcodeGenerator.kt` tanpa ketergantungan jaringan eksternal.
  - Membangun `OnlineTrackingManager.kt` untuk sinkronisasi **Portal Web Tracking Online** (GitHub Pages: `index.html`, `.nojekyll`, `tickets.json` yang tersanitasi tanpa data sensitif/HPP/PIN) otomatis 4 detik setelah data servis berubah, serta pembuatan kartu tracking PNG siap bagikan.
  - Menambahkan dukungan **Deep-Link Bot Telegram** (`https://t.me/<bot>?start=SRV-xxx`) di `TelegramBotPreferences.kt`, `TelegramBotEngine.kt`, dan `TelegramCustomerResponder.kt` agar pelanggan yang memindai QR langsung melihat status tiket dan berlangganan notifikasi otomatis.
  - Mengintegrasikan QR Code, Barcode 1D Code-128, kode tiket `SRV-...`, tombol Salin/Bagikan Kartu QR/Sync, serta placeholder `{kode_servis}` & `{link_tracking}` WhatsApp ke `RepairSection.kt` (Pencarian kode, Detail Servis, dan Struk/Tanda Terima digital & cetak).
  - Menambahkan tab pengaturan **`Tracking Online`** (`OnlineTrackingSettings.kt`) di `SettingsSection.kt` untuk memilih mode link QR (`Otomatis`, `Portal Web Online`, `Bot Telegram`, `URL Kustom`), mengelola publikasi GitHub Pages, pratinjau QR/Barcode langsung, dan panduan setup.
- **Area Terdampak**: `BarcodeGenerator.kt`, `OnlineTrackingManager.kt`, `TelegramBotPreferences.kt`, `TelegramBotEngine.kt`, `TelegramCustomerResponder.kt`, `AppViewModel.kt`, `RepairSection.kt`, `OnlineTrackingSettings.kt`, `SettingsSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-010] Hapus Fitur Backup / Sinkronisasi Google Sheets
- **Permintaan**: Hapus backup google sheets.
- **Ringkasan Perubahan**:
  - Menghapus kartu pengaturan dan dialog panduan *Sinkronisasi Google Sheets* di `SettingsSection.kt` serta menyesuaikan nomor urut kartu *Auto Backup DB ke GitHub* menjadi bagian `5` (`GitHubBackupCard.kt`).
  - Menghapus `SheetManager.kt`, properti/StateFlow Google Sheets dan method sinkronisasi/impor di `AppViewModel.kt`.
  - Menonaktifkan (comment out) dependensi Google Sheets API client (`google-api-services-sheets`, `google-api-client-android`, `google-http-client-gson`) di `app/build.gradle.kts` untuk optimasi ukuran APK.
- **Area Terdampak**: `SettingsSection.kt`, `GitHubBackupCard.kt`, `AppViewModel.kt`, `SheetManager.kt` (dihapus), `app/build.gradle.kts`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-009] Pembuatan Aturan Dokumentasi Pekerjaan & Change Log
- **Permintaan**: Buat aturan setelah selesai mengerjakan tugas: catat setiap pekerjaan yang selesai dikerjakan, dan catat log fitur aplikasi terkini seperti change log.
- **Ringkasan Perubahan**:
  - Membuat `/PROJECT_RULES.md` yang menetapkan standar pencatatan pekerjaan selesai dan pembaruan changelog.
  - Membuat `/WORK_LOG.md` untuk merekam riwayat tugas yang selesai dikerjakan.
  - Membuat `/CHANGELOG.md` berisi riwayat perubahan (changelog) dan daftar fitur aplikasi terkini.
- **Area Terdampak**: Dokumentasi & aturan proyek (`PROJECT_RULES.md`, `WORK_LOG.md`, `CHANGELOG.md`).
- **Status Verifikasi**: Selesai (berkas dokumentasi dibuat dan disinkronkan dengan kondisi aplikasi terkini).

### [WL-008] Hapus Menu Estimasi Harga di Halaman Laporan
- **Permintaan**: Hapus menu estimasi harga di laporan.
- **Ringkasan Perubahan**:
  - Menghapus tab `"Estimasi Harga"` dari sub-tab navigasi halaman Laporan (`ReportSection.kt`).
  - Menghapus pemanggilan `PriceEstimationTab` serta import yang tidak lagi dipakai di halaman Laporan.
  - Halaman Laporan kini fokus pada tab `Ringkasan`, `Keuangan (SAK)`, dan `Grafik & Detail`.
- **Area Terdampak**: `ReportSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-007] Sembunyikan Katalog di Kasir Saat Membayar Transaksi Servis
- **Permintaan**: Sembunyikan katalog di kasir saat membayar transaksi servis.
- **Ringkasan Perubahan**:
  - Menyembunyikan bagian pencarian, pengurutan, dan grid `Katalog Sparepart` saat `pendingRepair != null`.
  - Menyembunyikan tombol ikon keranjang belanja ketika membayar servis dan isi keranjang masih kosong.
  - Membuka rincian tagihan servis (`showRepairBillDetail`) secara default saat masuk mode pembayaran servis agar detail jasa dan sparepart langsung terlihat jelas.
- **Area Terdampak**: `CashierSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-006] Perbaikan Error Kasir Saat Bayar dari Servis Selesai
- **Permintaan**: Periksa error kasir saat bayar dari servis selesai.
- **Ringkasan Perubahan**:
  - Memperbaiki perhitungan ganda pada sparepart dari toko lain yang sudah tercatat di `RepairRecord.usedPartsJson` dengan menandai item existing sebagai `itemType = "sparepart"` di `CashierSection.kt` dan mencegah penghitungan ulang di `CheckoutUseCase.kt`.
  - Memvalidasi `customerId` dan `repairRecordId` sebelum insert ke tabel `transactions` (mengubah ID `0` atau tidak valid menjadi `null` dan nama kosong menjadi `"Umum"`) untuk mencegah error SQLite `FOREIGN KEY constraint failed`.
  - Mereset state sisa input pembayaran (`discountInput`, `amountPaidInput`, `selectedPaymentMethod`, modal) setiap kali `pendingRepair` baru dibuka atau dibatalkan, menambah sanitasi input angka, toleransi floating-point pada validasi bayar, serta proteksi double-tap tombol proses bayar.
- **Area Terdampak**: `CashierSection.kt`, `CheckoutUseCase.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-005] Sparepart Dari Toko Lain di Data Servis (Harga Beli, Harga Jual, Jumlah)
- **Permintaan**: Tambah sparepart dari toko lain dengan mencantumkan harga beli dan harga jual serta jumlah di data servis.
- **Ringkasan Perubahan**:
  - Menambahkan dukungan input, edit, dan tampilan sparepart dari toko lain (`costPrice`, `sellPrice`, `qty`) pada form tambah/edit servis, dialog diagnosa, dan dialog detail servis.
  - Mengintegrasikan pembacaan dan tampilan rincian harga beli/jual part toko lain pada transaksi Kasir dan laporan profit tanpa mengurangi stok inventaris internal.
- **Area Terdampak**: `RepairSection.kt`, `CashierSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-004] Pelanggan Tanpa Nomor HP & Transaksi Servis Tanpa Data Pelanggan (Umum)
- **Permintaan**: Izinkan tambah pelanggan baru tanpa nomor HP; izinkan tambah transaksi servis baru tanpa data pelanggan sehingga masuk ke Umum.
- **Ringkasan Perubahan**:
  - Menjadikan nomor HP opsional saat menambah/mengedit pelanggan.
  - Mengizinkan penyimpanan transaksi servis baru tanpa memilih pelanggan terdaftar (`customerId = null`, nama default `"Umum"`), termasuk penyesuaian pada ekspor/konteks terkait.
- **Area Terdampak**: `CustomerSection.kt`, `SettingsSection.kt`, `AppViewModel.kt`, `RepairSection.kt`, `CsvHelper.kt`, `DatabaseAiContextBuilder.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-003] Bot Telegram Layanan Pelanggan & Pembaruan Token
- **Permintaan**: Tambahkan bot Telegram untuk kebutuhan layanan pelanggan (cek servisan, estimasi biaya & waktu pengerjaan, jam buka, lokasi, garansi, dll.) serta pembaruan token bot.
- **Ringkasan Perubahan**:
  - Mengimplementasikan engine polling, client API Telegram, responder layanan pelanggan otomatis (`/cek`, `/estimasi`, `/jambuka`, `/lokasi`, `/garansi`, deteksi natural language), dan halaman pengaturan Bot Telegram lengkap dengan simulator chat dan notifikasi update status servis otomatis.
- **Area Terdampak**: `data/telegram/*`, `TelegramBotSettings.kt`, `AppViewModel.kt`, `MainLayout.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-002] Fitur Aktifkan / Nonaktifkan User
- **Permintaan**: Tambah fitur aktifkan/nonaktifkan user sehingga user nonaktif (misal kasir) tidak bisa membuka aplikasi.
- **Ringkasan Perubahan**:
  - Menambahkan status aktif/nonaktif pada entitas pengguna, manajemen toggle status di pengaturan user, serta validasi login/sesi agar akun nonaktif diblokir dari akses aplikasi.
- **Area Terdampak**: `Entities.kt`, `AppViewModel.kt`, `AuthSection`, `SettingsSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-001] Alarm Pengingat Suara & Getar Berkelanjutan (Maks. 3 Menit)
- **Permintaan**: Pengingat dapat membunyikan suara dan getar terus-menerus maksimal 3 menit sampai user menekannya.
- **Ringkasan Perubahan**:
  - Menambahkan layanan alarm pengingat berkelanjutan dengan suara dan getaran hingga maksimal 3 menit serta tombol/banner untuk menghentikan alarm aktif dari layar utama maupun notifikasi.
- **Area Terdampak**: `NotesRemindersSection`, `ReminderAlarmService`, `MainLayout.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).
