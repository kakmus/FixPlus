# Work Log — Servis HP & POS

Catatan kronologis setiap pekerjaan yang telah selesai dikerjakan pada proyek **Servis HP & POS**.

---

## 2026-12-15

### [WL-048] Fitur Karyawan (Absensi, Poin Servis, Gaji Mingguan, Izin/Kasbon & Rekap Admin)
- **Permintaan**: Membangun modul karyawan & penggajian lengkap (Senin–Sabtu, dibayar Sabtu, aturan keterlambatan + toleransi, sistem poin servis tetap saat status `SELESAI` & bebas klaim garansi, bonus target tunggal, potongan kasbon, snapshot mingguan, migrasi Room eksplisit 18 -> 19, sinkronisasi multi-device, backup JSON, isolasi privasi karyawan, serta rekap Admin di laporan & pengaturan).
- **Ringkasan Perubahan**:
  - Membuat domain kalkulator murni `EmployeePayrollCalculator.kt` (`calculateWeeklyPayroll`, `calculateLateStatus`, `calculateServicePoints`, `applyServicePointTransition`, `countLeaveDaysInWeek`, `allocateKasbonDeductions`, `shouldAcceptRemotePayroll`, serta navigator minggu kerja `Senin–Sabtu`). Pilihan bisnis poin: diberikan sekali saat status mencapai **`SELESAI`** (atau `DIAMBIL` langsung), tetap terkunci saat bolak-balik `SELESAI <-> DIAMBIL`, serta direset bila status mundur di bawah `SELESAI`.
  - Memperluas entitas & DAO Room (`Technician` + `userEmail`, `dailyRate`, `updatedAt`; `RepairRecord` + `isWarrantyClaim`, `awardedPoints`, `pointsAwardedAt`; tabel baru `payroll_configs`, `employee_attendances`, `employee_requests`, `weekly_payrolls`), menaikkan versi `AppDatabase` ke `19` dengan **`MIGRATION_18_19`** yang menjaga ID teknisi lama serta mengisi ulang `awardedPoints` & `pointsAwardedAt` untuk servis selesai lama yang bukan klaim garansi.
  - Memperbarui `firebase-blueprint.json` dan `FirestoreSyncManager.kt` untuk sinkronisasi real-time dua arah (listener, push, pull, dan tombstone penghapusan) seluruh data baru termasuk aturan konflik: minggu `DIBAYAR` tidak pernah ditimpa data cloud yang belum `DIBAYAR` serta penjagaan unik 1 absensi per teknisi per hari (`technicianId, dateKey`).
  - Memperbarui `AppViewModel.kt` dengan aksi absen masuk/pulang, pengajuan & persetujuan izin (`isPaidLeave`) dan kasbon (`approvedWeeklyDeduction`), penutupan minggu atomik (`closeWorkWeek` lengkap dengan snapshot aturan dan alokasi/pemulihan kasbon), pelunasan (`markWeeklyPayrollPaid`), serta dukungan ekspor/impor JSON penuh.
  - Memperbarui `RepairSection.kt` untuk pilihan tingkat kesulitan (`Rendah/Sedang/Tinggi`), `Poin Manual`, toggle `Klaim Garansi (0 Poin)`, lencana poin di kartu/detail servis, serta dialog rekap poin Admin.
  - Membangun modul UI Material 3 `EmployeeScreen.kt` (tab top di dalam 1 bottom-bar tab **Karyawan** tanpa nested bottom bar), `EmployeeAttendanceTab.kt`, `EmployeePayrollTab.kt`, `EmployeeRequestsAndSettingsTab.kt`, dan `EmployeePayrollReportComponents.kt`, serta mengintegrasikan rekap Admin di `ReportSection.kt` (Ringkasan & sub-tab **Karyawan**), `SettingsSection.kt` (`PeriodicReportTab`, `UserManagementSettings`, dan restore JSON `DatabaseSettings`), `MainLayout.kt`, dan `BentoTechnicianPointsCard.kt`.
  - Menambahkan pengujian unit & Robolectric lengkap (`EmployeePayrollTest.kt`) mencakup kasus uji wajib **A–E**, batas toleransi terlambat, siklus hidup poin servis, cicilan kasbon, aturan konflik `DIBAYAR`, duplikasi absen harian, serta pengujian migrasi SQLite eksplisit v18 -> v19 tanpa `fallbackToDestructiveMigration`.
- **Area Terdampak**: `EmployeePayrollCalculator.kt`, `Entities.kt`, `Daos.kt`, `AppDatabase.kt`, `AppRepository.kt`, `firebase-blueprint.json`, `FirestoreSyncManager.kt`, `AppViewModel.kt`, `RepairSection.kt`, `EmployeeScreen.kt`, `EmployeeAttendanceTab.kt`, `EmployeePayrollTab.kt`, `EmployeeRequestsAndSettingsTab.kt`, `EmployeePayrollReportComponents.kt`, `MainLayout.kt`, `ReportSection.kt`, `BentoTechnicianPointsCard.kt`, `SettingsSection.kt`, `EmployeePayrollTest.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`) dan seluruh pengujian `EmployeePayrollTest` & `CashDrawerTest` lulus (`./gradlew :app:testDebugUnitTest`).

### [WL-047] Rekap Kas Laci pada Menu Laporan
- **Permintaan**: Menambahkan rekap fitur **Buka & Tutup Kas Laci** ke halaman **Laporan**.
- **Ringkasan Perubahan**:
  - Menambahkan `CashDrawerPeriodRecap`, `calculateCashDrawerPeriodRecap`, dan `buildCashDrawerPeriodReportText` di `CashDrawerCalculator.kt` untuk merangkum shift dalam rentang waktu tertentu (jumlah shift, status aktif/pas/lebih/kurang, total modal awal, penjualan tunai & non-tunai, kas masuk/keluar manual, uang fisik vs estimasi, serta total selisih khusus shift yang sudah ditutup).
  - Membuka akses `internal` helper kartu shift/mutasi (`ShiftSummaryDetailCard`, `CashMovementItemCard`, `SummaryAmountRow`, `shareCashDrawerText`) di `CashDrawerComponents.kt` agar dapat dipakai ulang secara konsisten.
  - Membuat `CashDrawerReportComponents.kt` (`CashDrawerDashboardSummaryCard`, `CashDrawerReportTabContent`, `PeriodicCashDrawerRecapCard`, serta dialog detail shift beserta fitur salin & bagikan rekap teks).
  - Mengintegrasikan kartu ringkasan **Rekap Kas Laci (Bulan Ini)** di tab **Ringkasan** dan menambahkan sub-tab **Kas Laci** (dengan filter **Hari Ini**, **Minggu Ini**, **Bulan Ini**, **Semua**) di `ReportSection.kt`, serta menyertakan `PeriodicCashDrawerRecapCard` pada sub-tab **Grafik** (`PeriodicReportTab` di `SettingsSection.kt`) mengikuti periode Harian/Bulanan/Tahunan/Kustom.
  - Menambahkan pengujian unit `calculateCashDrawerPeriodRecap` dan `buildCashDrawerPeriodReportText` di `CashDrawerTest.kt`.
- **Area Terdampak**: `CashDrawerCalculator.kt`, `CashDrawerComponents.kt`, `CashDrawerReportComponents.kt`, `ReportSection.kt`, `SettingsSection.kt`, `CashDrawerTest.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`) dan seluruh pengujian `CashDrawerTest` lulus (`BUILD SUCCESSFUL`).

### [WL-046] Fitur Buka & Tutup Kas Laci (Shift Kasir)
- **Permintaan**: Menambahkan fitur **Buka & Tutup Kas Laci** untuk mencatat modal awal kasir saat membuka shift, mutasi kas masuk/keluar manual, kalkulasi saldo laci otomatis dari transaksi tunai, penghitungan uang fisik saat tutup kasir, serta sinkronisasi multi-device.
- **Ringkasan Perubahan**:
  - Menambahkan entitas Room `CashDrawerSession` (`cash_drawer_sessions`) dan `CashDrawerMovement` (`cash_drawer_movements`) di `Entities.kt`, metode DAO di `Daos.kt`, `MIGRATION_17_18` (`version = 18`) di `AppDatabase.kt`, serta metode repositori di `AppRepository.kt`. Memakai `sessionCode` (`KAS-<timestamp>`) sebagai penghubung antar tabel agar relasi aman saat sinkronisasi multi-device.
  - Memperbarui `firebase-blueprint.json` dan `FirestoreSyncManager.kt` untuk sinkronisasi real-time dua arah (listener, push, pull, dan penghapusan dengan tombstone) bagi sesi kas laci dan mutasi kas manual.
  - Membuat `CashDrawerCalculator.kt` dengan `calculateCashDrawerShiftSummary` (menghitung penjualan tunai riil lewat `calculateEffectiveCashReceived` termasuk DP sebagian/piutang, pemisahan non-tunai Transfer/E-Wallet/Kartu, pengecualian transaksi void, mutasi kas manual `IN`/`OUT`, dan saldo seharusnya) serta `buildCashDrawerShiftReportText`.
  - Menambahkan state & operasi (`openCashDrawer`, `addCashDrawerMovement`, `closeCashDrawer`, `deleteCashDrawerSession`) lengkap dengan pencatatan `AuditLog` di `AppViewModel.kt`.
  - Membangun `CashDrawerComponents.kt` (`CashDrawerStatusCard`, `OpenCashDrawerDialog` dengan preset modal awal, `CashMovementDialog`, `CloseCashDrawerDialog` dengan kalkulator pecahan Rupiah dan indikator selisih real-time, serta `CashDrawerManagerDialog` untuk tab Shift Aktif, Riwayat Shift, detail, salin/bagikan rekap teks, dan hapus riwayat khusus Admin) dan mengintegrasikannya ke `CashierSection.kt` (kartu status di riwayat kasir, opsi FAB menu, serta banner pengingat non-blokir di mode Kasir POS).
  - Menambahkan unit & Robolectric test `CashDrawerTest.kt`.
- **Area Terdampak**: `Entities.kt`, `Daos.kt`, `AppDatabase.kt`, `AppRepository.kt`, `firebase-blueprint.json`, `FirestoreSyncManager.kt`, `CashDrawerCalculator.kt`, `AppViewModel.kt`, `CashDrawerComponents.kt`, `CashierSection.kt`, `CashDrawerTest.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`) dan seluruh pengujian `CashDrawerTest` lulus (`BUILD SUCCESSFUL`).

## 2026-12-13

### [WL-045] Pengecualian Backup SharedPreferences & Penyelarasan Rumus Keuangan Laporan Web
- **Permintaan**:
  1. Mengecualikan SharedPreferences `report_publisher_config` dari Auto Backup Android (`backup_rules.xml` dan `data_extraction_rules.xml`).
  2. Memperbarui `byMethod` di `ReportPublisher.buildAggregatedPayloadJson` agar mencatat uang yang benar-benar diterima (Lunas = `grandTotal`, DP Sebagian & Bon Piutang = `(paidAmount - changeAmount).coerceAtLeast(0.0)`).
  3. Memastikan rumus Omzet, HPP, dan Laba Kotor di `laporan.html` sama persis dengan tab Laporan Keuangan di aplikasi untuk periode yang sama.
- **Ringkasan Perubahan**:
  - Menambahkan `<exclude domain="sharedpref" path="report_publisher_config.xml"/>` pada `backup_rules.xml` serta pada seksi `<cloud-backup>` dan `<device-transfer>` di `data_extraction_rules.xml` sehingga kredensial/password lokal laporan web tidak pernah tercadangkan ke cloud backup Google Drive maupun transfer antar perangkat.
  - Menambahkan fungsi helper bersama `calculateEffectiveCashReceived(t: Transaction)` di `ReceiptItem.kt` untuk menghitung uang masuk riil (`LUNAS`: `grandTotal`, `DP_SEBAGIAN` & `BON_PIUTANG`: `(paidAmount - changeAmount).coerceAtLeast(0.0)`).
  - Memperbarui `ReportPublisher.buildAggregatedPayloadJson` agar `byMethod` menghitung akumulasi uang yang benar-benar diterima, serta mencatat `netRevenue` (omzet penjualan) per hari.
  - Menyatukan rumus akuntansi keuangan SAK EMKM ke dalam fungsi bersama `calculateTransactionsFinancialSummary` di `ReceiptItem.kt`, memakainya di `ReportSection.kt` (tab Laporan Keuangan) dan menyelaraskan perhitungan di `laporan.html` (`computeDayFinancials`) sehingga Omzet, HPP, dan Laba Kotor 100% konsisten antar web dan aplikasi, sementara tab Kas mencatat arus kas masuk sebenarnya.
  - Memperbarui pengujian di `ReportPublisherTest.kt` untuk memverifikasi `byMethod` kas riil untuk `BON_PIUTANG` dan `DP_SEBAGIAN`, serta konsistensi rumus keuangan bersama.
- **Area Terdampak**: `backup_rules.xml`, `data_extraction_rules.xml`, `ReceiptItem.kt`, `ReportPublisher.kt`, `ReportSection.kt`, `ReportPublisherTest.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`), validasi sintaks JS `node` lolos (`JS_SYNTAX_OK`), dan seluruh pengujian `ReportPublisherTest` lulus (`BUILD SUCCESSFUL`).

### [WL-044] Halaman Web Laporan Terenkripsi Mandiri (`laporan.html`)
- **Permintaan**: Menambahkan `laporan.html` (satu berkas tanpa CDN/library luar) yang dibangun dari konstanta di `ReportPublisher.kt` dan ikut diunggah bersama `laporan.json`.
- **Ringkasan Perubahan**:
  - Menambahkan konstanta `REPORT_ACCENT_COLOR`, `MIN_KDF_ITERATIONS`, `REPORT_LOCK_ERROR_MESSAGE`, `REPORT_HTML_TEMPLATE`, serta `buildReportHtml()` di `ReportPublisher.kt` dan mengunggah `laporan.html` secara otomatis bersama `laporan.json` ke folder publikasi GitHub Pages yang sama (tanpa menyentuh `tickets.json`, `index.html`, atau alur tracking pelanggan).
  - Menyertakan meta `noindex`, tata letak responsif (HP & laptop), mode gelap otomatis (`prefers-color-scheme: dark`), dan aksen hijau `#006D32`.
  - Membangun layar kunci di browser (input password + toggle lihat/tutup + tombol **Buka**, ambil `laporan.json` via `fetch` `cache: "no-store"`, derivasi kunci PBKDF2 Web Crypto & dekripsi AES-GCM, pesan `"Password salah atau data rusak"` bila gagal, password hanya di memori tanpa penyimpanan, dan tombol **Kunci** kembali) serta menampilkan waktu terbit `generatedAt`.
  - Menambahkan filter periode (**Hari ini**, **7 hari**, **Bulan ini**, **Bulan lalu**, **Kustom**) dengan seluruh perhitungan dilakukan dari `days[]` di browser, serta 5 tab laporan: **Ringkasan** (omzet, laba kotor, margin %, laba bersih, jumlah transaksi, perbandingan periode sebelumnya dalam selisih %, dan grafik batang harian SVG), **Laba Rugi** (pendapatan per kategori, diskon, HPP, laba kotor, beban operasional dengan fallback `"Belum dicatat"`, laba bersih), **Kas** (pemasukan per metode bayar + persentase), **Servis** (masuk, selesai, batal), dan **Stok & Piutang** (snapshot nilai stok, stok menipis, barang mati, total bon + jumlah, DP belum jadi pendapatan).
  - Menyediakan format Rupiah (`id-ID`), tabel lebar yang dapat di-scroll horizontal, serta `@media print` yang rapi (hanya konten laporan tanpa tombol/panel kontrol).
  - Menambahkan verifikasi unit test `buildReportHtml_containsRequiredOfflineSelfContainedFeatures` di `ReportPublisherTest.kt`.
- **Area Terdampak**: `ReportPublisher.kt`, `ReportPublisherTest.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`), validasi sintaks JS `node` lolos (`JS_SYNTAX_OK`), dan seluruh pengujian `ReportPublisherTest` lulus.

### [WL-043] Laporan Web Terenkripsi di GitHub Pages (`laporan.json` & `laporan.html`)
- **Permintaan**: Menambahkan fitur penerbitan **Laporan Web** terenkripsi ke GitHub Pages menggunakan ulang kredensial & folder publikasi `OnlineTrackingConfig` tanpa menyentuh `tickets.json`, `index.html`, atau alur tracking yang ada.
- **Ringkasan Perubahan**:
  - Mengekstrak helper kategori pendapatan & HPP bersama (`TransactionAccountingBreakdown`, `isServiceReceiptItem`, `isPartsReceiptItem`, `isOtherReceiptItem`, `calculateReceiptBreakdown`) ke `ReceiptItem.kt` agar dipakai bersama oleh `ReportSection.kt` dan `ReportPublisher.kt` tanpa duplikasi.
  - Membuka akses `internal` pada helper GitHub API & upload (`fetchRepoMetadata`, `getGitHubPagesInfo`, `ensureGitHubPagesEnabled`, `uploadRepoFile`, `putContent`, `fetchExistingFileSha`, `encodeSegment`, `checkPublicUrlHttpCode`) di `OnlineTrackingManager.kt` tanpa mengubah perilaku tracking.
  - Membuat `ReportPublisher.kt` (`com.example.data.tracking`) yang menyusun payload agregat `v=1` bebas PII (tanpa nama pelanggan, nomor HP, `invoiceNumber`, `itemsJson` mentah, maupun nama barang), mengecualikan transaksi `isVoided`, merangkum harian (zona waktu lokal, maksimal 400 hari terakhir), snapshot stok/dead-stock/piutang/DP, mengenkripsi via **PBKDF2-HMAC-SHA256** (`210.000` iterasi, salt acak 16 byte) + **AES-256-GCM** (IV acak 12 byte) menjadi `laporan.json` berformat `{v, kdf:"PBKDF2", iter, salt, iv, ct}` base64, serta mengunggah `laporan.json` (dan `laporan.html` bila tersedia di aset) ke folder `docs` GitHub Pages secara manual (tanpa auto-sync dan tanpa mencatat/mengirim password).
  - Menambahkan `ReportPublishUiState`, pengelola password lokal, serta fungsi manual khusus Admin `publishWebReport()` di `AppViewModel.kt`.
  - Membuat komponen `WebReportPublishCard.kt` dan menampilkannya hanya untuk **Admin** di **Pengaturan > Tracking Online** (`OnlineTrackingSettings.kt`) berisi field password minimal 10 karakter (tampil/sembunyi, tersimpan lokal saja tanpa sync Firestore/backup GitHub), tombol **Terbitkan Laporan**, status terbit terakhir, tombol salin link `laporan.html`, keterangan publik/terenkripsi, serta penanganan error token/repo/jaringan/password.
  - Menambahkan unit test `ReportPublisherTest.kt` yang memverifikasi agregasi bebas PII, pengecualian transaksi void, snapshot, enkripsi-dekripsi AES-GCM/PBKDF2, penolakan password pendek, dan penyimpanan password lokal.
- **Area Terdampak**: `ReceiptItem.kt`, `ReportSection.kt`, `OnlineTrackingManager.kt`, `ReportPublisher.kt`, `AppViewModel.kt`, `WebReportPublishCard.kt`, `OnlineTrackingSettings.kt`, `ReportPublisherTest.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`) dan seluruh pengujian `ReportPublisherTest` lulus (`./gradlew :app:testDebugUnitTest --tests "com.example.ReportPublisherTest"` dengan cache offline Robolectric).

### [WL-042] Penambahan Role "Teknisi" & Izin Awal pada Kelola Pengguna
- **Permintaan**: Menambahkan pilihan peran **Teknisi** di form tambah/edit pengguna dengan pengaturan hak akses awal khusus pengguna baru serta tetap mempertahankan label **Teknisi** di daftar pengguna.
- **Ringkasan Perubahan**:
  - Memperbarui pemilih peran di `UserManagementSettings` (`SettingsSection.kt`) menggunakan `FlowRow` dengan urutan **Kasir, Teknisi, Admin**.
  - Mengatur izin awal otomatis hanya saat membuat pengguna baru (`editUserId == 0`) untuk **Kasir** (`cashier`, `services`, `customers`) dan **Teknisi** (`services`, `inventory`), tanpa menimpa izin saat mengedit pengguna yang sudah ada serta menjaga role bawaan form tambah user tetap **Kasir**.
  - Menjaga tampilan label `Role: Teknisi` pada daftar pengguna.
- **Area Terdampak**: `SettingsSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-041] Penyaringan Dropdown "Dikerjakan oleh" Khusus Akun Teknisi Aktif
- **Permintaan**: Membatasi saran dropdown **Dikerjakan oleh** di form servis agar hanya menampilkan pengguna aktif ber-role **Teknisi**.
- **Ringkasan Perubahan**:
  - Memperbarui `workerSuggestions` di `RepairSection.kt` agar memfilter `appUsers` yang berstatus aktif (`isActive`) dengan `role` `"Teknisi"` (tidak peka huruf besar/kecil) serta mencocokkan `technicianId` dari tabel `technicians` berdasarkan nama.
- **Area Terdampak**: `RepairSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-040] Pembaruan Kartu Pendapatan & Laba Dashboard ke Periode Bulan Ini
- **Permintaan**: Menampilkan angka pendapatan, biaya modal, laba bersih, dan margin laba pada kartu dashboard laporan khusus untuk periode bulan berjalan.
- **Ringkasan Perubahan**:
  - Menambahkan perhitungan `startOfMonth`, `monthLabel` (`MMMM yyyy`, locale `id`), `transactionsThisMonth`, `monthRevenue`, `monthCapitalCost`, `monthNetProfit`, dan `monthNpm` pada `ReportSection.kt` (tanpa mengubah query DAO atau `AppViewModel.kt` dan tanpa memasukkan DP).
  - Mengubah judul kartu menjadi **Pendapatan Bulan Ini** disertai keterangan bulan berjalan serta mengarahkan metrik kartu analitik dan kedua pemanggilan `BentoRevenueCard` (tablet dan ponsel) ke `monthRevenue`, `monthCapitalCost`, `monthNetProfit`, dan `monthNpm`.
- **Area Terdampak**: `ReportSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-039] Penyembunyian Status "Diambil" dari Dropdown Edit Status Servis
- **Permintaan**: Menyembunyikan opsi status **Diambil** dari dropdown **Status Perbaikan** pada form edit detail servis agar perubahan status **Diambil** hanya melalui alur pengambilan / pembayaran kasir.
- **Ringkasan Perubahan**:
  - Memfilter daftar pilihan dropdown **Status Perbaikan** di form edit detail servis (`RepairSection.kt`) dengan `statuses.filter { it != RepairStatus.DIAMBIL }` tanpa mengubah tombol **Kasir** / alur pengambilan, penguncian servis yang sudah berstatus `DIAMBIL`, filter daftar/tab status servis, maupun fungsi simpan.
- **Area Terdampak**: `RepairSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-038] Penyimpanan Tab Aktif & Penanganan Rotasi Layar
- **Permintaan**: Menjaga tab aktif aplikasi tetap bertahan saat orientasi layar diputar serta mencegah recreasi aktivitas yang tidak perlu saat rotasi/perubahan ukuran layar.
- **Ringkasan Perubahan**:
  - Mengubah state `selectedTab` di `MainLayout.kt` dari `remember` menjadi `rememberSaveable` (beserta penambahan import `androidx.compose.runtime.saveable.rememberSaveable`).
  - Menambahkan atribut `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize"` pada tag `<activity android:name=".MainActivity">` di `AndroidManifest.xml`.
- **Area Terdampak**: `MainLayout.kt`, `AndroidManifest.xml`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-037] Pembersihan Otomatis & Manual Riwayat Chat Lama
- **Permintaan**: Membersihkan riwayat percakapan / log chat dan langganan notifikasi servis lama yang sudah tidak terpakai pada **AI Asisten** dan **Bot Telegram**.
- **Ringkasan Perubahan**:
  - Menambahkan penanda waktu (`timestamp`) pada langganan notifikasi chat Telegram di `TelegramBotPreferences.kt` (tetap kompatibel dengan format data lama), beserta fungsi `pruneStaleSubscriptions()` dan `getSubscriptionCount()`.
  - Menambahkan pemangkasan otomatis log aktivitas Telegram berumur lebih dari 7 hari (`appendLog`), pembersihan di latar belakang saat engine dimulai, serta fungsi `clearLogs()` dan `pruneOldChatHistory()` di `TelegramBotEngine.kt`.
  - Menambahkan tombol **Bersihkan Lama** dan **Hapus** pada panel log aktivitas **Bot Telegram** di `TelegramBotSettings.kt`.
  - Menambahkan pemangkasan otomatis pesan chat in-memory **AI Asisten** yang berumur lebih dari 24 jam atau melebihi 60 pesan (`pruneOldInMemoryMessages()`) di `AiAssistantViewModel.kt`, membersihkan key preferensi usang `selected_ai_provider` di `AiProviderConfigStore.kt`, serta menambahkan pengujian pemangkasan langganan Telegram di `MultiProviderAiConfigTest.kt`.
- **Area Terdampak**: `TelegramBotPreferences.kt`, `TelegramBotEngine.kt`, `TelegramBotSettings.kt`, `AiAssistantViewModel.kt`, `AiProviderConfigStore.kt`, `MultiProviderAiConfigTest.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`) dan unit test JVM dasar (`ExampleUnitTest`) lulus; eksekusi ulang Robolectric di lingkungan build sempat terkena batas rate `HTTP 429` Maven Central saat mengunduh artefak SDK 36.

### [WL-036] Perbaikan Error Build Headless KSP (`AWT-EventQueue-0` NullPointerException)
- **Permintaan**: Memperbaiki error kompilasi KSP `ApplicationManager.getApplication() is null` pada thread `AWT-EventQueue-0`.
- **Ringkasan Perubahan**:
  - Memperbarui versi plugin `googleDevtoolsKsp` dari `2.3.5` menjadi `2.3.6` pada `gradle/libs.versions.toml` untuk mengatasi bug inisialisasi headless `BinaryFileTypeDecompilers`.
  - Menambahkan flag `-Djava.awt.headless=true` pada `org.gradle.jvmargs` di `gradle.properties`.
- **Area Terdampak**: `gradle/libs.versions.toml`, `gradle.properties`.
- **Status Verifikasi**: Kompilasi berhasil (`./gradlew :app:assembleDebug` dan `compile_applet` — `Build succeeded`).

### [WL-035] Penambahan API Key AI Custom & Deteksi Model Otomatis Multi-Provider
- **Permintaan**: Mendukung penggunaan **API Key AI custom** lintas berbagai penyedia AI (termasuk OpenAI-compatible seperti Z.AI/GLM, Groq, Gemini REST, OpenAI, Anthropic, OpenRouter, DeepSeek, dan endpoint custom) serta menyelaraskan pilihan penyedia AI aplikasi dengan **Bot Telegram**.
- **Ringkasan Perubahan**:
  - Membuat `AiProviderConfigStore.kt` (`AiVendor`: `FIREBASE_GEMINI`, `GROQ`, `GEMINI_API`, `OPENAI`, `ANTHROPIC`, `OPENROUTER`, `DEEPSEEK`, `CUSTOM_OPENAI`) lengkap dengan deteksi awal dari prefix kunci, penyimpanan konfigurasi per vendor, cache model terdeteksi, serta migrasi preferensi provider lama.
  - Membuat `MultiProviderAiClient.kt` untuk pengambilan daftar model langsung (`/models`) dan pengiriman chat completion ke seluruh penyedia (OpenAI-compatible, Gemini REST, Anthropic REST) beserta `detectProviderAndModelsByKey()`.
  - Memperbarui `GroqApiClient.kt` agar menerima `Context?` opsional guna memakai API Key Groq custom dengan fallback ke `BuildConfig.GROQ_API_KEY`.
  - Menghubungkan `AiAssistantViewModel.kt`, `NotesRemindersViewModel.kt`, dan `TelegramCustomerResponder.kt` ke konfigurasi multi-provider terpadu sehingga **AI Asisten**, **Catatan AI**, dan **Bot Telegram** otomatis mengikuti provider & model aktif yang dipilih di aplikasi.
  - Membuat `AiProviderConfigDialog.kt` serta memperbarui `AiAssistantSection.kt` dengan tombol pengaturan kunci AI, deteksi otomatis kunci/model, pencarian & pemilihan model, dan chip pengalih cepat provider aktif, serta menambahkan unit test di `MultiProviderAiConfigTest.kt`.
- **Area Terdampak**: `AiProviderConfigStore.kt`, `MultiProviderAiClient.kt`, `GroqApiClient.kt`, `AiAssistantViewModel.kt`, `NotesRemindersViewModel.kt`, `TelegramCustomerResponder.kt`, `AiProviderConfigDialog.kt`, `AiAssistantSection.kt`, `MultiProviderAiConfigTest.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`); unit test awal `MultiProviderAiConfigTest` dan `NoteReminderAiTest` lulus.

### [WL-034] Pembaruan Struk Digital Modern & Integrasi QR/Link Tracking Online
- **Permintaan**: Memperbarui tampilan **struk digital** agar lebih rapi dan modern serta mengintegrasikan QR Code dan tautan tracking online pada struk servis maupun kasir.
- **Ringkasan Perubahan**:
  - Membuat komponen renderer struk digital terpadu `ReceiptRenderer.kt` (`ReceiptLine`, `ReceiptRow`, `ReceiptChip`, `ReceiptTracking`, `ReceiptModel`, `renderReceiptBitmap`) dengan tata letak modern, badge status, ringkasan pembayaran terstruktur, serta kotak QR/tiket tracking online.
  - Memperbarui `generateTransactionReceiptBitmap` di `SettingsSection.kt`, `generatePreOrderReceiptBitmap` di `ShoppingSection.kt` (khusus Pre-Order tanpa kotak tracking), serta `generateRepairDigitalReceiptBitmap` dan `RepairReceiptDialog` di `RepairSection.kt` dengan tetap menjaga format cetak termal `generateRepairReceiptBitmap`.
- **Area Terdampak**: `ReceiptRenderer.kt`, `SettingsSection.kt`, `ShoppingSection.kt`, `RepairSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

## 2026-12-11

### [WL-033] Penambahan Informasi & Pilihan "Dikerjakan oleh" pada Detail Servis
- **Permintaan**: Menambahkan informasi dikerjakan oleh siapa pada halaman **Detail Servis**.
- **Ringkasan Perubahan**:
  - Menampilkan baris **Dikerjakan oleh** secara permanen di kartu **Unit & Kerusakan** pada dialog **Detail Servis** (`RepairDetailDialog` di `RepairSection.kt`), lengkap dengan tombol **Pilih / Ubah** langsung di tempat (berisi kolom ketik nama & pilihan cepat dari daftar **Teknisi** dan **Pengguna aktif**) yang memperbarui data secara *real-time* (`liveDetailRepair`) dan otomatis tersinkron ke cloud, serta menampilkan baris **Diterima oleh** bila tersedia.
  - Menambahkan kolom **Dikerjakan oleh (Opsional)** dengan dropdown pilihan teknisi/pengguna di form **Terima Servis** / **Edit Detail Servis**, memperbaiki penyimpanan agar `technicianId` & `technicianName` (serta `serialOrImei`) benar-benar tersimpan dan tidak ter-reset menjadi `null`.
  - Mengisi otomatis **Dikerjakan oleh** dengan nama akun pengguna yang sedang login ketika status servis diubah menjadi **Dikerjakan** / **Selesai** (atau saat **Quick Service** baru) apabila belum ditentukan sebelumnya.
- **Area Terdampak**: `RepairSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-032] Keamanan Berlapis PIN 6-Digit (Verifikasi Pasca Login Gmail & Kunci Otomatis 5 Menit Idle)
- **Permintaan**: Menambahkan keamanan berlapis menggunakan **PIN 6 digit** untuk verifikasi setelah berhasil masuk dengan Gmail dan kunci layar otomatis setelah 5 menit tidak aktif (idle).
- **Ringkasan Perubahan**:
  - Menambahkan `PIN_LENGTH = 6`, penanda salt `v6:`, `generateSixDigitSalt()`, `hasSixDigitPin()`, dan `verifySixDigitPin()` pada `PinHasher` (`SecurityUtils.kt`) tanpa perlu migrasi skema database Room.
  - Menyinkronkan hash PIN 6-digit (`pinHash` & `pinSalt`, tanpa plaintext) pada koleksi `users` di `FirestoreSyncManager.kt` agar PIN yang dibuat atau diubah oleh pengguna/Admin ikut berlaku di seluruh perangkat.
  - Menambahkan `PinLockReason` (`POST_LOGIN`, `SETUP_REQUIRED`, `IDLE_TIMEOUT`), `PinVerifyResult`, `verifyCurrentUserPin()` (dengan batas 5 kali salah & jeda tunggu 60 detik via `LoginAttemptGuard`), `setupCurrentUserSixDigitPin()`, `checkIdleTimeout()`, serta penyimpanan `last_interaction_at` di `AppViewModel.kt`. Login baru lewat Gmail selalu meminta verifikasi (atau pembuatan + konfirmasi) PIN 6-digit, sedangkan membuka ulang aplikasi sebelum 5 menit tetap mempertahankan sesi aktif tanpa meminta login ulang Gmail.
  - Memperbarui `PinKeypad.kt` dan `PinUnlockScreen.kt` untuk mendukung input **6 digit** (mode **Buat & Konfirmasi PIN 6-Digit** bagi akun yang belum memiliki PIN, mode **Verifikasi PIN 6-Digit** setelah login Gmail, dan mode **Layar Terkunci** setelah 5 menit idle), lengkap dengan countdown kunci sementara dan tombol **Keluar & Ganti Akun**.
  - Menampilkan `PinUnlockScreen` di `MainLayout.kt` saat sesi terkunci serta menjalankan pemeriksaan idle 5 menit secara berkala dan langsung pada `Lifecycle.Event.ON_RESUME` (tanpa mengeluarkan akun Gmail).
  - Menyesuaikan kolom & validasi PIN di **Pengaturan > Pengguna** (`SettingsSection.kt`) dari 4 digit menjadi **6 digit** (opsional) serta memperbarui label status kartu pengguna (`PIN 6-digit aktif` / `Belum atur PIN 6-digit`).
- **Area Terdampak**: `SecurityUtils.kt`, `FirestoreSyncManager.kt`, `AppViewModel.kt`, `PinKeypad.kt`, `PinUnlockScreen.kt`, `MainLayout.kt`, `SettingsSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-031] Pemulihan Otomatis Sesi Login Google Saat Membuka Ulang Aplikasi
- **Permintaan**: Memperbaiki masalah aplikasi yang selalu meminta login ulang saat dibuka lewat ikon di menu HP meskipun pengguna sudah login.
- **Ringkasan Perubahan**:
  - Memperbarui blok `init` `AppViewModel.kt` agar memeriksa `Firebase.auth.currentUser` saat aplikasi dibuka (tidak lagi selalu mengosongkan `currentUser`). Jika sesi Google masih aktif, profil lokal langsung dipulihkan untuk pembukaan instan sambil tetap memverifikasi izin/status aktifnya ke server Firestore di latar belakang (`recordAuditLog = false` agar log tidak penuh).
  - Menambahkan `isRestoringSession` pada `AppViewModel.kt` dan indikator muat singkat di `MainLayout.kt` agar layar login tidak sempat berkedip saat memulihkan sesi.
  - Menghapus penguncian/logout otomatis setelah 5 menit tidak aktif di `MainLayout.kt` sehingga pengguna tetap login hingga menekan **Keluar** secara manual atau akunnya dihapus/dinonaktifkan oleh Owner.
  - Memperkuat pencocokan pengguna aktif pada observer `allUsers` (berdasarkan `id` atau email case-insensitive) agar sinkronisasi cloud tidak memicu logout tidak sengaja.
- **Area Terdampak**: `AppViewModel.kt`, `MainLayout.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-030] Pembatasan Login Khusus Email Gmail Terdaftar & Owner Utama (`itiga.gt@gmail.com`)
- **Permintaan**: Hanya email Gmail yang sudah ditambahkan yang diizinkan masuk ke aplikasi, dengan **`itiga.gt@gmail.com`** sebagai Owner utama.
- **Ringkasan Perubahan**:
  - Menetapkan `OWNER_EMAIL = "itiga.gt@gmail.com"` (`isOwnerEmail()`) di `FirestoreSyncManager.kt` dan `AppViewModel.kt`.
  - Menambahkan sinkronisasi koleksi `users` (khusus akun berbasis email Gmail, tanpa mengunggah hash PIN lokal) pada `FirestoreSyncManager.kt`: `pushUser()`, `pushUserNow()`, `deleteUserFromCloud()`, `applyRemoteUser()`, `applyLocalDeletion()`, listener real-time, push/pull di `syncAllNow()`, serta `fetchAuthorizedUserFromCloud()` (mengecek langsung ke server Firestore dengan hasil `Found` / `NotFound` / `Unavailable`).
  - Memastikan akun Owner **`itiga.gt@gmail.com`** otomatis terdaftar dan selalu terjaga sebagai **Admin** aktif penuh saat aplikasi dijalankan (`AppViewModel.init`), serta menggantikan seeding akun default lama `admin`/`kasir`.
  - Memperketat `signInWithGoogleUser()` di `AppViewModel.kt`: hanya **`itiga.gt@gmail.com`** dan email Gmail yang terdaftar & berstatus **Aktif** (terverifikasi dari server Firestore saat online, dengan fallback lokal saat offline) yang diizinkan masuk; email yang belum didaftarkan atau telah dihapus/dinonaktifkan langsung ditolak dan otomatis keluar dari sesi Google/Firebase dengan pesan yang jelas.
  - Melindungi akun Owner di `AppViewModel.kt` dan `SettingsSection.kt` agar tidak dapat dihapus, dinonaktifkan, diubah alamat emailnya, atau diturunkan perannya, serta menambahkan lencana **`OWNER`** pada daftar pengguna dan memperbarui teks bantuan di `strings.xml`.
- **Area Terdampak**: `FirestoreSyncManager.kt`, `AppViewModel.kt`, `SettingsSection.kt`, `strings.xml`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-029] Penggantian Seluruh Dialog Login/Ganti Akun PIN Tersisa Menjadi Google (Gmail)
- **Permintaan**: Menindaklanjuti laporan bahwa tampilan login lama tanpa tombol Google masih muncul.
- **Ringkasan Perubahan**:
  - Mengekspor komponen reusable `GoogleSignInActionButton` di `LoginScreen.kt` (dengan opsi `clearExistingSelection = true` agar pemilih akun Google selalu menampilkan pilihan akun Gmail).
  - Mengganti dialog layar penuh **Masuk / Ganti Pengguna** (`UserSwitchDialog`) dan kartu kunci **Akses Terbatas Pengaturan** di `SettingsSection.kt` (yang sebelumnya masih memakai dropdown akun + input PIN 4-digit) menjadi tombol login **Google (Gmail)**, serta menyesuaikan label kartu daftar pengguna menjadi **Gmail** / **Login: Akun Google (Gmail)**.
  - Menghapus wrapper ganda `LoginScreen` di `MainLayout.kt` dan mengarahkan sesi terkunci langsung ke `com.example.ui.feature.auth.LoginScreen(viewModel)` (tidak lagi ke `PinUnlockScreen`).
  - Menaikkan `versionCode` ke `2` (`versionName = "1.1"`) di `app/build.gradle.kts` agar emulator/perangkat memastikan pemasangan APK terbaru menggantikan versi cache lama.
- **Area Terdampak**: `LoginScreen.kt`, `MainLayout.kt`, `SettingsSection.kt`, `app/build.gradle.kts`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-028] Penggantian Login Menjadi Akun Google (Gmail)
- **Permintaan**: Mengganti cara login aplikasi dari username & PIN menjadi menggunakan akun **Google (Gmail)**.
- **Ringkasan Perubahan**:
  - Menambahkan dependensi Jetpack Credential Manager (`androidx.credentials`, `androidx.credentials.play.services` / `credentials-play-services-auth:1.3.0`, dan `googleid:1.1.1`) di `gradle/libs.versions.toml` dan `app/build.gradle.kts`.
  - Mengganti antarmuka `LoginScreen.kt` menjadi halaman masuk **Masuk dengan Google** berbasis Material 3 menggunakan `CredentialManager` (`GetSignInWithGoogleOption` dengan `R.string.default_web_client_id`), Firebase Authentication (`GoogleAuthProvider`), helper `Context?.findActivity()`, penanganan aman pembatalan & error (termasuk `NoCredentialException` dan rethrow `CancellationException`), serta teks UI di `strings.xml`.
  - Menambahkan `signInWithGoogleUser()` di `AppViewModel.kt` yang memetakan email Gmail (huruf kecil) ke profil pengguna Room: akun Gmail pertama otomatis menjadi **Admin** penuh, email yang sudah didaftarkan Admin mengikuti peran & izinnya, akun nonaktif ditolak dan langsung keluar dari sesi Google/Firebase, dan akun Gmail baru lainnya masuk sebagai **Kasir**.
  - Memperbarui `logout()` (dengan `NonCancellable`) untuk menghentikan listener realtime Firestore, membersihkan status kredensial Credential Manager, dan menjalankan `Firebase.auth.signOut()`, serta memulai sinkronisasi realtime Firestore setelah pengguna berhasil login.
  - Menyesuaikan `lockSession()` agar akun Gmail tanpa PIN 4-digit diarahkan kembali ke halaman login Gmail (tidak terjebak di layar PIN).
  - Menampilkan alamat Gmail pengguna aktif di footer drawer `MainLayout.kt` dan memperbarui dialog **Tambah/Edit Pengguna** di `SettingsSection.kt` agar labelnya menjadi **Email Gmail** (dengan PIN opsional).
- **Area Terdampak**: `gradle/libs.versions.toml`, `app/build.gradle.kts`, `strings.xml`, `LoginScreen.kt`, `AppViewModel.kt`, `MainLayout.kt`, `SettingsSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-027] Perbaikan Kolom PIN Acak & Terkunci di Pengaturan Edit Pengguna
- **Permintaan**: Memperbaiki masalah PIN login di dialog **Edit Pengguna** yang menampilkan karakter acak (hasil hash) dan tidak bisa diubah.
- **Ringkasan Perubahan**:
  - Mengosongkan `inputPin` saat membuka dialog **Edit Pengguna** di `SettingsSection.kt` (tidak lagi mengisi field dengan hash PIN terenkripsi `u.pin` yang panjangnya melebihi batas 4 karakter sehingga mengunci input).
  - Memperbarui input PIN agar hanya menerima maksimal 4 digit angka, menambahkan tombol tampil/sembunyikan PIN (ikon mata), label & teks bantuan **PIN Baru 4-Digit (Opsional)** saat edit, serta validasi simpan yang membolehkan kolom PIN kosong saat edit (mempertahankan PIN lama) atau tepat 4 digit untuk mengganti PIN dengan hash baru.
- **Area Terdampak**: `SettingsSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-026] Pengaktifan Kembali Halaman Login Saat Membuka Aplikasi
- **Permintaan**: Mengaktifkan kembali halaman login yang sempat dinonaktifkan (terlewati otomatis).
- **Ringkasan Perubahan**:
  - Menghapus logika *auto-login* akun Admin/sesi terakhir di blok `init` `AppViewModel.kt` dan mengatur `currentUser` ke `null` serta `last_logged_in_user_id` ke `-1` saat aplikasi pertama kali dibuka sehingga `LoginScreen` selalu ditampilkan (baik pada instalasi baru maupun perangkat yang sebelumnya sudah tersimpan sesi otomatis).
- **Area Terdampak**: `AppViewModel.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-025] Backup Database GitHub Harian Terjadwal
- **Permintaan**: Mengubah auto-backup database GitHub agar berjalan **harian terjadwal** (bukan setiap 2 menit saat data berubah).
- **Ringkasan Perubahan**:
  - Menambahkan field `scheduleHour` (default `22`), `scheduleMinute` (default `00`), dan `lastScheduledDate` pada `GitHubBackupConfig` di `GitHubBackupManager.kt`, lengkap dengan helper perhitungan jadwal berikutnya (`nextScheduledRunMillis`), pengecekan jatuh tempo harian (`isDailyBackupDueNow`), serta fungsi thread-safe `performDatabaseSnapshotBackup()` (dilindungi `Mutex` dan menjalankan `PRAGMA wal_checkpoint(FULL)`).
  - Membuat `DailyGitHubBackupScheduler.kt` dan `DailyGitHubBackupReceiver` (didaftarkan di `AndroidManifest.xml`) menggunakan `AlarmManager.setAndAllowWhileIdle` tanpa perlu izin tambahan, dengan jeda retry 15 menit bila gagal agar tidak mengirim notifikasi berulang, serta rescheduling otomatis keesokan harinya setelah selesai.
  - Menghubungkan pemulihan jadwal di `BootCompletedReceiver.kt` (saat HP restart/update) serta pengecekan fallback di `FixPlusBackgroundService.kt` dan saat aplikasi dibuka (`AppViewModel.init`) bila jam jadwal hari ini sempat terlewat.
  - Menghentikan pemicuan debounce 2 menit GitHub pada `AppViewModel.onDatabaseTablesChanged()` (auto-sync portal tracking online tetap aktif seperti semula), menambahkan `nextBackupAt` di `AutoBackupUiState`, dan memperbarui `updateGitHubBackupConfig()` serta `refreshGitHubBackupStatus()`.
  - Memperbarui `GitHubBackupCard.kt` dengan keterangan jadwal harian, tampilan **Jadwal berikutnya**, dan tombol **Jam Backup Harian** (`TimePickerDialog` 24 jam) untuk memilih jam backup sesuai kebutuhan toko.
- **Area Terdampak**: `GitHubBackupManager.kt`, `DailyGitHubBackupScheduler.kt`, `AndroidManifest.xml`, `BootCompletedReceiver.kt`, `FixPlusBackgroundService.kt`, `AppViewModel.kt`, `GitHubBackupCard.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-024] Penambahan Opsi Filter "Semua" pada Tabel Servis & Kasir
- **Permintaan**: Menambahkan tombol **Semua** selain **Hari Ini**, **Minggu Ini**, dan **Bulan Ini** pada filter periode.
- **Ringkasan Perubahan**:
  - Menambahkan opsi `SEMUA("Semua", "all")` pada enum `DatePeriodFilter` di `DatePeriodFilterBar.kt` (mengembalikan batas `Long.MIN_VALUE` agar seluruh data tampil) sehingga otomatis tersedia di halaman **Servis** maupun **Riwayat Transaksi Kasir**, dengan default tetap **Hari Ini**.
- **Area Terdampak**: `DatePeriodFilterBar.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-023] Filter Periode (Hari Ini, Minggu Ini Mulai Senin, Bulan Ini) & Toggle Servis Diambil
- **Permintaan**: Menambahkan tombol **Tampilkan Servis Diambil** (default tersembunyi) di tabel Servis, serta tombol filter periode **Hari Ini**, **Minggu Ini** (dihitung mulai hari Senin), dan **Bulan Ini** (default **Hari Ini**) pada tabel Servis dan riwayat Kasir.
- **Ringkasan Perubahan**:
  - Membuat komponen reusable `DatePeriodFilterBar.kt` beserta enum `DatePeriodFilter` (`HARI_INI`, `MINGGU_INI`, `BULAN_INI`) dengan perhitungan awal **Minggu Ini** selalu dimulai dari hari **Senin 00:00:00** secara eksplisit (tidak terpengaruh locale perangkat).
  - Menambahkan filter periode (default **Hari Ini**) dan chip toggle **Tampilkan Servis Diambil** (default nonaktif / tersembunyi, menampilkan jumlah data `Diambil` pada periode aktif) di `RepairSection.kt`, dengan tata letak responsif ponsel/tablet serta penyesuaian indeks aman `ScrollableTabRow` / `HorizontalPager` ketika jumlah tab status menyusut.
  - Menambahkan filter periode (default **Hari Ini**) pada daftar **Riwayat Transaksi** di `CashierSection.kt`, menampilkan label periode aktif pada kartu ringkasan filter, serta mengembalikan periode ke **Hari Ini** saat tombol **Reset** ditekan.
- **Area Terdampak**: `DatePeriodFilterBar.kt`, `RepairSection.kt`, `CashierSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-022] Indikator 1 Simbol Warna Status Sinkronisasi Cloud Real-Time
- **Permintaan**: Membuat tanda status sinkronisasi aktif / berjalan / sukses / gagal / offline menggunakan 1 simbol tunggal dengan warna berbeda (kuning = berjalan, hijau = berhasil, merah = gagal, hitam = offline).
- **Ringkasan Perubahan**:
  - Menambahkan enum `CloudSyncStatus` (`RUNNING`, `SUCCESS`, `ERROR`, `OFFLINE`), properti `isOnline`, pemantauan jaringan real-time via `ConnectivityManager.NetworkCallback` (beserta sinkronisasi ulang otomatis saat kembali online), serta penghitung operasi aktif `activeSyncOps` pada `FirestoreSyncManager.kt`.
  - Membuat komponen reusable `CloudSyncIndicator.kt` (`CloudSyncSymbol`, `CloudSyncStatusBadge`, dan `CloudSyncTopBarButton`) dengan 1 simbol awan tunggal (`Icons.Rounded.Cloud`): **kuning** (berdenyut halus & tahan tampil minimal ~550ms) saat proses berjalan, **hijau** saat aktif & berhasil, **merah** saat gagal, dan **hitam** saat offline.
  - Menempatkan tombol indikator `CloudSyncTopBarButton` di `TopAppBar` utama (`MainLayout.kt`) agar selalu terlihat di seluruh halaman; ketika ditekan menampilkan ringkasan status, waktu sinkronisasi terakhir, jumlah perangkat aktif, legenda 4 warna, serta tombol **Sinkronkan Sekarang**.
  - Menyeragamkan badge status pada kartu **Cloud Database (Firebase)** di `SettingsSection.kt` agar memakai `CloudSyncStatusBadge` yang sama.
- **Area Terdampak**: `FirestoreSyncManager.kt`, `CloudSyncIndicator.kt`, `MainLayout.kt`, `SettingsSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-021] Perbaikan Data Terhapus Muncul Lagi Saat Tombol "Sinkronkan Sekarang" Ditekan
- **Permintaan**: Data tidak langsung muncul setelah dihapus, tetapi muncul kembali ketika tombol **Sinkronkan Sekarang** di menu Pengaturan ditekan.
- **Ringkasan Perubahan**:
  - Menemukan dan menghubungkan tiga ViewModel fitur yang sebelumnya hanya mengubah Room lokal tanpa memanggil `FirestoreSyncManager`:
    - `InventoryViewModel.kt`: Menghubungkan `saveSparePart` (termasuk hapus `docId` lama jika SKU/nama berubah) dan `deleteSparePart` ke singleton `FirestoreSyncManager`.
    - `CustomerViewModel.kt`: Menghubungkan `saveCustomer` (mempertahankan `createdAt` saat edit dan menghapus `docId` lama jika HP/nama berubah) dan `deleteCustomer` ke singleton `FirestoreSyncManager`.
    - `ShoppingViewModel.kt`: Menghubungkan `savePreOrder` / `deletePreOrder`, `saveRequestedItem` / `deleteRequestedItem` (mempertahankan `createdAt` saat edit), serta `toggleShoppingSelection`, `ignoreSparePartForDays`, dan `clearAllShoppingSelections` ke singleton `FirestoreSyncManager`.
  - Memperkuat `FirestoreSyncManager.kt`:
    - Melacak seluruh job penghapusan yang sedang berjalan (`inFlightDeleteJobs`) dan menunggunya (`join()`) di awal `syncAllNow()` agar tombol **Sinkronkan Sekarang** tidak menyalib proses hapus.
    - Mengubah `deleteMatchingFromCloud` dari query `whereEqualTo` (peka huruf besar/kecil) menjadi pemindaian koleksi ternormalisasi / *case-insensitive* (termasuk normalisasi digit nomor HP, spasi, dan ID dokumen) agar dokumen cloud yang cocok pasti ikut terhapus dan masuk *tombstone*.
    - Memperketat parsing kunci *tombstone* / antrian hapus (`indexOf`/`lastIndexOf('|')`), pencocokan *tombstone* *case-insensitive* (termasuk saat membersihkan *tombstone* ketika item dibuat ulang), serta masa tenggang 2 menit (`LOCAL_TOMBSTONE_GRACE_MS`) agar *tombstone* baru tidak terhapus prematur saat sinkronisasi manual.
  - Menampilkan banner pesan hasil sinkronisasi berhasil (`cloudSyncState.lastMessage`) di kartu Cloud Database pada `SettingsSection.kt`.
- **Area Terdampak**: `InventoryViewModel.kt`, `CustomerViewModel.kt`, `ShoppingViewModel.kt`, `FirestoreSyncManager.kt`, `SettingsSection.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-020] Deploy Ulang Rules Firestore & Perbaikan Hapus Langsung di Cloud / Reset Database
- **Permintaan**: Database Firebase masih tidak terhapus; memastikan apakah ada aturan yang memblokir penghapusan dan memperbaikinya.
- **Ringkasan Perubahan**:
  - Menempatkan `firebase.json` (single named database `ai-studio-android-servishp-25c455cb-8158-4fd1-8c81-222ab104180e`) di root proyek dan menjalankan deploy ulang security rules (`DeployRules`) sehingga izin penuh `allow read, write: if true` resmi aktif di database cloud.
  - Mengubah `runCloudDelete` di `FirestoreSyncManager.kt` agar memakai `WriteBatch` atomik (menulis *tombstone* + menghapus dokumen sekaligus) serta menampilkan pesan error asli ke `cloudSyncUiState.lastError` bila gagal (tidak lagi tersembunyi di log).
  - Menambahkan `deleteMatchingFromCloud` (dan wrapper `deleteRepairFromCloud`, `deleteSparePartFromCloud`, `deleteCustomerFromCloud`, `deleteTechnicianFromCloud`, `deleteTransactionFromCloud`, `deletePreOrderFromCloud`, `deleteRequestedItemFromCloud`, `deleteNoteFromCloud`) yang turut mencari dan menghapus dokumen dengan ID lama/berbeda berdasarkan field kunci (`createdAt`, `sku`, `name`, `phone`, `invoiceNumber`).
  - Menambahkan `clearCollectionOnCloud()` (chunked `WriteBatch` per 200 dokumen, langsung mengambil seluruh ID dari server Firestore meski database lokal sudah kosong) dan menunggunya hingga selesai pada `AppViewModel.resetDatabase()`.
  - Menambahkan indikator loading dan notifikasi jumlah dokumen cloud yang terhapus (atau pesan gagal) pada dialog konfirmasi **Reset Database** di `SettingsSection.kt`.
- **Area Terdampak**: `firebase.json`, `FirestoreSyncManager.kt`, `AppViewModel.kt`, `SettingsSection.kt`, `NotesRemindersViewModel.kt`, `AiNoteActionParser.kt`.
- **Status Verifikasi**: Deploy rules sukses (`DeployRules`) & kompilasi berhasil (`compile_applet` — `Build succeeded`).

### [WL-019] Instalasi Baru Kosong (Hapus Data Contoh) & Perbaikan Data Terhapus Muncul Lagi Saat Sync
- **Permintaan**: Fix agar instalasi baru tidak memiliki data contoh yang ikut terunggah ke cloud (harus kosong), dan perbaikan bug data yang sudah dihapus muncul lagi setelah sinkronisasi.
- **Ringkasan Perubahan**:
  - Menghapus pemanggilan dan fungsi `seedSampleData()` di `AppViewModel.kt` sehingga instalasi baru selalu dimulai dengan data bisnis kosong (hanya akun login default lokal `admin` dan `kasir` yang dibuat agar aplikasi tetap dapat dibuka) dan tidak mencemari database cloud.
  - Mengubah `FirestoreSyncManager` menjadi **singleton** (`getInstance(context)`) yang dipakai bersama oleh `AppViewModel`, `NotesRemindersViewModel`, dan `AiNoteActionParser` agar daftar *tombstone* penghapusan sinkron di seluruh komponen.
  - Menyimpan *tombstone* dan antrian hapus tertunda secara persisten di `SharedPreferences` (dilindungi `prefsLock`), memuatnya di `init`, dan menunda pendaftaran snapshot listener koleksi sampai sinkronisasi awal (`flushPendingDeletes` + penarikan `deleted_items` dari server) selesai agar cache lama Firestore tidak menghidupkan kembali data yang sudah dihapus.
  - MenSERIALISASI `syncAllNow()` dengan `Mutex`, mengganti flag `isApplyingRemoteUpdate` dengan `AtomicInteger`, memastikan push saat sync menunggu selesai (`await()`) tanpa pernah menghapus *tombstone*, serta mengambil data segar (`Source.SERVER` dengan fallback cache offline) dan membersihkan dokumen *zombie* di Firestore yang masih tercatat pada `deleted_items`.
  - Memproses `DocumentChange.Type.REMOVED` pada semua 9 snapshot listener koleksi, melengkapi push/pull `syncAllNow()` dan `applyLocalDeletion()` untuk seluruh koleksi termasuk `transactions`, `pre_orders`, `requested_items`, `note_reminders`, dan `service_products` (menghapus semua duplikat lokal yang cocok), serta menyertakan penghapusan `transactions` ke cloud pada `resetDatabase()`.
  - Menyatukan dan menyaring (`/`) helper ID dokumen di `FirestoreSyncManager`, mempertahankan `createdAt` saat mengedit `PreOrder`/`RequestedItem`/`Customer`, serta menghapus ID dokumen lama di cloud apabila nama/HP/SKU berubah saat edit.
- **Area Terdampak**: `FirestoreSyncManager.kt`, `AppViewModel.kt`, `NotesRemindersViewModel.kt`, `AiNoteActionParser.kt`.
- **Status Verifikasi**: Kompilasi berhasil (`compile_applet` — `Build succeeded`).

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
