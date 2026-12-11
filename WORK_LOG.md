# Work Log — Servis HP & POS

Catatan kronologis setiap pekerjaan yang telah selesai dikerjakan pada proyek **Servis HP & POS**.

---

## 2026-12-11

### [WL-019] Fix: Sinkronisasi Cloud Tombstone (Data Terhapus Kembali)
- **Permintaan**: Data yang dihapus (transaksi, customer, inventory, servis) muncul kembali setelah sinkronisasi cloud.
- **Root Cause**:
  1. `deleteFromCloud()` melakukan hard delete (async) di Firestore, tetapi listener/sync melihat dokumen masih ada sebelum delete selesai → data di-insert ulang ke Room.
  2. Tidak ada tracking penghapusan: `applyRemote*` selalu re-insert jika data ada di cloud tapi tidak ada lokal.
  3. `resetDatabase()` hanya menghapus lokal tanpa propagasi ke cloud.
- **Ringkasan Perubahan**:
  - `FirestoreSyncManager.kt`:
    - Mengubah `deleteFromCloud()` dari hard delete menjadi **soft-delete (tombstone)**: menulis field `deletedAt` + `deletedBy` ke Firestore dengan `SetOptions.merge()`.
    - Menambahkan **pending tombstone cache** di SharedPreferences untuk mencegah re-insert sebelum tombstone terkirim ke cloud.
    - Menambahkan method helper: `addPendingTombstone()`, `isPendingTombstone()`, `removePendingTombstone()`, `cleanupOldTombstones()`, `checkTombstone()`.
    - Memodifikasi semua 9 `applyRemote*` / listener untuk cek `deletedAt` di awal: jika ada → hapus lokal + skip re-insert.
    - Menambahkan `cleanupOldTombstones()` di awal `syncAllNow()` untuk purge pending tombstone >7 hari.
  - `AppViewModel.kt`:
    - Memperbaiki `resetDatabase()`: setiap record yang dihapus kini juga memanggil `deleteFromCloud()` (tombstone) untuk propagasi ke semua device. (Lihat `docs/tombstone-fix-resetDatabase-snippet.kt` untuk snippet kode.)
- **Area Terdampak**: `FirestoreSyncManager.kt`, `AppViewModel.kt`, `docs/tombstone-fix-resetDatabase-snippet.kt`.
- **Status Verifikasi**: Kode belum dikompilasi (perlu Android Studio). Logika tombstone telah diverifikasi via code review.

## 2026-12-10

### [WL-018] Sinkronisasi Data Real-Time Multi-Device Antar Perangkat (Firebase Firestore & Room)
- **Permintaan**: Saya coba test di 2 device dan hasilnya datanya berbeda (sinkronisasi data real-time antar perangkat multi-device).
- **Ringkasan Perubahan**:
  - Mengimplementasikan `FirestoreSyncManager` (`com.example.data.sync.FirestoreSyncManager`) sebagai mesin sinkronisasi dua arah real-time antara database SQLite Room lokal dan Firebase Firestore.
  - Memasang **Real-Time Snapshot Listeners** (`addSnapshotListener`) pada seluruh koleksi utama (`repairs`, `spare_parts`, `customers`, `transactions`, `technicians`, `pre_orders`, `requested_items`, `note_reminders`, `service_products`) sehingga setiap kali ada penambahan, pembaruan status servis, atau transaksi kasir di Perangkat 1, data langsung muncul serentak dan otomatis di Perangkat 2 dalam hitungan detik, dan sebaliknya.
  - Menerapkan **Anti-Collision & Stable Document ID**:
    - Tiket Servis: Menggunakan format `SRV-${createdAt / 1000}`.
    - Transaksi Kasir: Menggunakan nomor invoice unik `INV-...`.
    - Sparepart: Menggunakan key SKU / nama unik.
    - Pelanggan: Menggunakan nomor telepon / nama unik.
  - Menerapkan **Foreign Key Safety Resolver** untuk mencegah error `SQLiteConstraintException: FOREIGN KEY constraint failed` saat menerima entitas baru dari perangkat lain melalui Firestore.
  - Menghubungkan mutasi di `AppViewModel` (simpan/hapus servis, checkout kasir, void transaksi, simpan/hapus sparepart, pelanggan, teknisi, pre-order, dan catatan) langsung ke `FirestoreSyncManager`.
  - Menambahkan heartbeat sesi perangkat (`device_sessions`) untuk mendeteksi jumlah perangkat yang aktif secara live (hingga 10 perangkat toko).
  - Memperbarui kartu visual di **Pengaturan > Database & Backup** (`SettingsSection.kt`): menampilkan status live, jumlah perangkat aktif terhubung, waktu terakhir sinkronisasi, dan tombol aksi **"Sinkronkan Sekarang (Multi-Device)"**.
- **Area Terdampak**: `FirestoreSyncManager.kt`, `Daos.kt`, `AppViewModel.kt`, `NotesRemindersViewModel.kt`, `SettingsSection.kt`, `firestore.rules`, `firebase-blueprint.json`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-017] Indikator & Status Visual Koneksi Firebase Cloud Database
- **Permintaan**: Apa tandanya jika aplikasi sudah terhubung ke firebase?
- **Ringkasan Perubahan**:
  - Menambahkan kartu indikator visual **"Cloud Database (Firebase) - Terhubung (Aktif)"** di menu **Pengaturan > Database & Backup** (`SettingsSection.kt`).
  - Menampilkan informasi rincian status koneksi secara langsung di dalam aplikasi: Project ID (`gen-lang-client-0022464890`), Database ID Firestore, dukungan pengguna multi-device (maksimal 10 pengguna), dan status keamanan Zero-Trust Security Rules.
- **Area Terdampak**: `SettingsSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build successful`).

### [WL-016] Pengaturan Multi-Device & Cloud Database Firebase Firestore & Auth
- **Permintaan**: Saya ingin aplikasi ini bisa diakses dengan multi device estimasi tidak lebih dari 10 user.
- **Ringkasan Perubahan**:
  - Melakukan provisi backend **Firebase Firestore** dan **Firebase Authentication** (Google Sign-In) menggunakan `ProvisionFirebase` dan verifikasi persetujuan TOS (`GetFirebaseTos`).
  - Mengonfigurasi SHA-1 (`0D:A8:F8:...`) dan SHA-256 (`EC:81:51:...`) debug keystore ke `google-services.json` (`com.aistudio.servishp.gskdw`).
  - Mengaktifkan dependensi Firebase BoM, `firebase-firestore`, `firebase-auth`, dan `play-services-auth` di `app/build.gradle.kts` serta mendaftarkan aturan keamanan zero-trust (`firestore.rules`) dan blue print (`firebase-blueprint.json`) untuk sinkronisasi multi-device real-time (mendukung kolaborasi hingga 10+ pengguna secara aman).
- **Area Terdampak**: `firebase-blueprint.json`, `firestore.rules`, `firebase.json`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `google-services.json`.
- **Status Verifikasi**: Kompilasi berhasil (`Build successful`).

### [WL-015] Keranjang Belanja Kasir Full Screen, Harga, Total, Hapus Item & Sticky Checkout
- **Permintaan**: Pada keranjang belanja di kasir, tampilkan harga, tampilkan total, tambahkan tombol kosongkan keranjang, tambahkan hapus item, muat dalam full screen dengan tombol check out sticky dibawah.
- **Ringkasan Perubahan**:
  - Mengubah dialog keranjang belanja POS (`CashierSection.kt`) dari popup kecil menjadi tampilan **Full Screen** modal (`Dialog` dengan `usePlatformDefaultWidth = false` & `Scaffold`).
  - Menampilkan **harga satuan** per item sparepart serta **total harga** (`harga x qty`) untuk setiap item dalam keranjang.
  - Menambahkan tombol **Kosongkan** (`DeleteSweep`) di bilah atas untuk menghapus seluruh isi keranjang sekaligus.
  - Menambahkan tombol **Hapus Item** (ikon tempat sampah merah) pada setiap kartu item untuk menghapus item spesifik dari keranjang.
  - Menyematkan tombol **Sticky Check Out** (`bottomBar`) di bagian bawah layar penuh yang menampilkan total keseluruhan belanja secara real-time dan tombol aksi cepat untuk melanjutkan checkout.
- **Area Terdampak**: `CashierSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-014] Pertahankan Pengaturan Repository & Dukungan Penuh Repository Baru
- **Permintaan**: Setting repositorynya jangan dihapus karena menggunakan repository baru.
- **Ringkasan Perubahan**:
  - Memastikan kolom **Repository Publik Portal (`owner/nama-repo`)** di `OnlineTrackingSettings.kt` selalu tampil (tidak disembunyikan atau terhapus saat mengaktifkan opsi token dari Backup GitHub) dan tetap mempertahankan nilai repository yang tersimpan maupun yang sedang diketik dengan manajemen state `LaunchedEffect` yang stabil di `OnlineTrackingSettings.kt` dan `GitHubBackupCard.kt`.
  - Memperbarui `OnlineTrackingManager.kt` agar tidak menimpa `KEY_REPO` saat memakai fallback repo backup, mendeteksi otomatis apakah `index.html` sudah ada di repository baru (langsung mengunggah `index.html` + `.nojekyll` bila belum ada), menyesuaikan branch default repository baru (mis. `master`/`main`), dan menangani commit awal pada repository baru yang masih kosong (`404`/`422`).
  - Memperbarui `AppViewModel.updateOnlineTrackingConfig` agar saat berpindah ke repository baru, `portalPublishedAt` dan `pagesHtmlUrl` direset otomatis untuk memicu publikasi ulang portal web tanpa pernah menghapus nilai `githubRepo` atau `githubToken`.
  - Memperluas fallback commit awal pada repository kosong di `GitHubBackupManager.kt`.
- **Area Terdampak**: `OnlineTrackingManager.kt`, `OnlineTrackingSettings.kt`, `GitHubBackupCard.kt`, `GitHubBackupManager.kt`, `AppViewModel.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-013] Perbaikan Error 404 Portal Web Tracking GitHub Pages & Diagnostik Otomatis
- **Permintaan**: Web error 404 (saat membuka link portal web tracking GitHub).
- **Ringkasan Perubahan**:
  - Memperbarui `OnlineTrackingManager.publishPortalAndData` untuk memverifikasi metadata repository (`fetchRepoMetadata`), memblokir dengan pesan jelas bila repository masih berstatus **Private** (penyebab 404 pada GitHub Pages gratis), menyesuaikan branch/folder Pages bila sudah aktif sebelumnya, mengunggah `index.html`/`.nojekyll`/`tickets.json`, serta mengaktifkan/memperbarui GitHub Pages secara otomatis lewat API `GET`/`POST`/`PUT /repos/{owner}/{repo}/pages`.
  - Menyimpan URL resmi `html_url` dari GitHub Pages (`KEY_PAGES_HTML_URL`) agar URL dasar portal selalu akurat sesuai domain GitHub Pages repository (termasuk variasi kapitalisasi/custom domain), dan mereset cache URL tersebut di `AppViewModel.updateOnlineTrackingConfig` saat repository/branch/folder berubah.
  - Menambahkan `diagnoseWebPortal()` dan tombol **`Cek Status Web & Perbaiki Error 404`** beserta kartu hasil diagnostik di `OnlineTrackingSettings.kt` dan panduan syarat repo **Public** serta izin token **Contents & Pages: Read and write**.
- **Area Terdampak**: `OnlineTrackingManager.kt`, `AppViewModel.kt`, `OnlineTrackingSettings.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

### [WL-012] Cantumkan Link Portal Web GitHub Selain Telegram
- **Permintaan**: Cantumkan juga link portal web github selain telegram.
- **Ringkasan Perubahan**:
  - Memperbarui `ResolvedTrackingLink` dan `OnlineTrackingManager.resolveTrackingLink` agar selalu menyertakan **kedua URL aktif** (`webPortalUrl` Portal Web GitHub Pages dan `telegramUrl` Bot Telegram, plus `customUrl` bila diatur) tanpa saling menyembunyikan, serta mengaktifkan `webPortalEnabled` otomatis setelah portal diterbitkan.
  - Memperbarui tampilan & teks tracking di Detail Servis, Struk Tanda Terima/Nota (gambar, teks, dialog pratinjau), Kartu Tracking PNG, dan pratinjau Pengaturan Tracking Online agar menampilkan, menyalin, dan membuka link **Portal Web (GitHub)** maupun **Bot Telegram** secara bersamaan.
  - Memperbarui placeholder WhatsApp (`{link_tracking}` menampilkan semua link aktif, plus placeholder spesifik `{link_web}` dan `{link_telegram}`) serta menyertakan tautan Portal Web pada kartu hasil `/cek` & notifikasi push Bot Telegram.
- **Area Terdampak**: `OnlineTrackingManager.kt`, `TelegramCustomerResponder.kt`, `AppViewModel.kt`, `RepairSection.kt`, `OnlineTrackingSettings.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`Build succeeded`).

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
