# Changelog — Servis HP & POS

Semua perubahan penting pada aplikasi **Servis HP & POS** dicatat di berkas ini.

---

## [Terkini / Unreleased]

### Ditambahkan
- **Modul Karyawan (Absensi, Poin Servis, Gaji Mingguan, Izin/Kasbon & Rekap Admin)**:
  - **Karyawan / Teknisi**: Tab bawah **Karyawan** dengan sub-tab atas (*tanpa dua bottom bar*): **Absensi** (absen masuk/pulang 1x per hari, penanda terlambat lewat batas toleransi tanpa potong gaji), **Pekerjaan** (daftar servis milik sendiri & perolehan poin), **Pendapatan** (estimasi & slip gaji mingguan Senin–Sabtu, dibayar Sabtu, dengan sisa kasbon pribadi; tanpa angka keuangan toko maupun gaji pegawai lain), serta **Pengajuan** (izin tidak masuk & kasbon).
  - **Poin Servis Tetap**: Dihitung per tingkat kesulitan (`Rendah` 10, `Sedang` 25, `Tinggi` 50) atau poin manual (`pointsReward`), diberikan sekali saat status mencapai **`SELESAI`** (atau `DIAMBIL` langsung), nol poin untuk klaim garansi atau servis tanpa teknisi, terkunci saat bolak-balik `SELESAI <-> DIAMBIL`, serta otomatis kosong & dihitung ulang jika status mundur di bawah `SELESAI`.
  - **Admin**: Pengaturan aturan jam masuk, toleransi keterlambatan, nilai poin, target & bonus target satu tingkat, poin per kesulitan, serta tarif harian teknisi tanpa mengubah ID teknisi lama; pemrosesan izin (opsi tetap dibayar) & kasbon (potongan mingguan); aksi **Tutup Minggu** yang mengunci snapshot tarif/aturan ke slip, menandai **Dibayar** (terkunci dari penimpaan cloud), serta rekap di **Laporan** (Ringkasan & sub-tab **Karyawan**), **Laporan Berkala**, **Daftar Pengguna**, dan **Rekap Poin Servis** termasuk dukungan ekspor/impor backup JSON & sinkronisasi cloud multi-perangkat.
- **Buka & Tutup Kas Laci (Shift Kasir)**:
  - Kartu status **Kas Laci** langsung di tab **Kasir** (serta pengingat opsional di mode Kasir POS & opsi cepat di menu FAB) untuk membuka shift dengan modal awal (beserta preset nominal cepat) dan catatan pembukaan.
  - Pencatatan mutasi **Kas Masuk (+)** dan **Kas Keluar (-)** manual (seperti tambah modal, kembalian, belanja operasional, setor ke pemilik) selama shift berlangsung.
  - Perhitungan otomatis **Saldo Laci Seharusnya** (`Modal Awal + Penjualan Tunai Riil + Kas Masuk - Kas Keluar`) serta ringkasan terpisah transaksi non-tunai (Transfer, E-Wallet/QRIS, Kartu).
  - Dialog **Tutup Kas Laci** lengkap dengan **Kalkulator Pecahan Rupiah** interaktif, pengisian otomatis estimasi, dan indikator selisih kas (**Cocok / Pas**, **Lebih**, atau **Kurang**).
  - Modal **Kas Laci & Shift Kasir** untuk memantau shift aktif, melihat riwayat seluruh shift, menyalin/membagikan rekap shift via WhatsApp/teks, hapus riwayat shift (khusus Admin), pencatatan `AuditLog`, serta sinkronisasi real-time antar perangkat via Firestore.
  - **Rekap Kas Laci di Menu Laporan**: Ringkasan status & selisih kas laci bulan berjalan pada tab **Ringkasan**, sub-tab khusus **Kas Laci** (filter Hari Ini / Minggu Ini / Bulan Ini / Semua, rincian per shift, dialog detail, serta salin/bagikan rekap periode), dan sinkronisasi periode pada sub-tab **Grafik** (Harian, Bulanan, Tahunan, Kustom).
- **Laporan Web Terenkripsi di GitHub Pages (Khusus Admin)**:
  - Penerbitan manual `laporan.json` dan `laporan.html` (dibangun dari konstanta di `ReportPublisher.kt` sebagai satu berkas mandiri tanpa CDN/library luar) ke folder publikasi GitHub Pages yang sama tanpa mengubah `tickets.json`, `index.html`, maupun alur tracking pelanggan.
  - Payload agregat `v=1` bebas data pribadi (tanpa nama pelanggan, nomor HP, nomor faktur, `itemsJson` mentah, maupun nama barang), merangkum metrik transaksi & servis harian hingga 400 hari terakhir serta snapshot nilai stok, stok kritis, *dead stock*, piutang (`BON_PIUTANG`), dan DP aktif.
  - Seluruh isi laporan dienkripsi langsung di aplikasi menggunakan **PBKDF2-HMAC-SHA256** (`210.000` iterasi, salt acak 16 byte) dan **AES-256-GCM** (IV acak 12 byte); password disimpan lokal di perangkat saja (minimal 10 karakter) dan tidak pernah dikirim ke GitHub, Firestore, maupun log.
  - Halaman **`laporan.html`** responsif (HP & laptop), `noindex`, mode gelap otomatis, aksen `#006D32`, layar kunci Web Crypto (`fetch no-store`, PBKDF2 + AES-GCM, password hanya di memori, tombol **Kunci**), filter periode (**Hari ini**, **7 hari**, **Bulan ini**, **Bulan lalu**, **Kustom**), waktu terbit `generatedAt`, tabel Rupiah (`id-ID`) dengan scroll horizontal, print stylesheet rapi, serta 5 tab (**Ringkasan** dengan perbandingan periode sebelumnya & grafik batang harian SVG, **Laba Rugi**, **Kas**, **Servis**, dan **Stok & Piutang**).
  - Kartu **Laporan Web** khusus Admin di **Pengaturan > Tracking Online** lengkap dengan kolom password (tampil/sembunyi), tombol **Terbitkan Laporan**, status terbit terakhir, dan tombol salin link `laporan.html`.
- **Peran (Role) "Teknisi" di Kelola Pengguna**: Menambahkan pilihan role **Teknisi** (urutan Kasir, Teknisi, Admin) beserta pengaturan hak akses awal otomatis saat membuat pengguna baru (`Servis` & `Inventaris`), dan menyaring dropdown **Dikerjakan oleh** di form servis agar hanya menampilkan akun aktif ber-role **Teknisi**.
- **Dukungan Multi-Provider AI & API Key Custom**:
  - Pengaturan **API Key AI Custom** lintas penyedia di halaman **AI Asisten** (mendukung Firebase Gemini, Groq, Gemini REST API, OpenAI, Anthropic, OpenRouter, DeepSeek, serta endpoint OpenAI-compatible seperti Z.AI/GLM).
  - Deteksi otomatis jenis provider dan daftar model yang tersedia langsung dari API Key, pencarian & pemilihan model aktif, serta chip pengalih cepat provider yang juga otomatis digunakan bersama oleh **AI Asisten**, **Catatan AI**, dan **Bot Telegram**.
- **Struk Digital Modern (`ReceiptRenderer`)**: Desain ulang gambar struk digital yang lebih modern dan terstruktur untuk **Kasir POS**, **Tanda Terima / Nota Servis** (dilengkapi QR Code & link tracking online), dan **Pre-Order**.
- **Pembersihan Riwayat Chat & Langganan Lama**: Pembersihan otomatis riwayat pesan **AI Asisten** (lewat 24 jam atau >60 pesan), pemangkasan log aktivitas **Bot Telegram** berumur >7 hari dan langganan tiket lama yang sudah selesai, serta tombol manual **Bersihkan Lama** dan **Hapus** di pengaturan log Bot Telegram.
- **Informasi "Dikerjakan oleh" pada Detail Servis**: Dialog **Detail Servis** kini selalu menampilkan siapa yang mengerjakan servis (**Dikerjakan oleh**, beserta tombol **Pilih / Ubah** langsung dari daftar teknisi, pengguna aktif, atau ketik manual) serta **Diterima oleh**. Form **Terima / Edit Servis** juga menyediakan pilihan **Dikerjakan oleh**, dan nama akun yang sedang aktif otomatis terisi saat status dipindahkan ke **Dikerjakan** / **Selesai** jika belum dipilih.
- **Keamanan Berlapis PIN 6-Digit**:
  - Setiap login baru melalui **Google (Gmail)** kini dilanjutkan dengan verifikasi **PIN 6 digit** (bagi akun yang belum memiliki PIN 6 digit, aplikasi otomatis meminta pengguna membuat dan mengonfirmasi PIN baru).
  - **Kunci Layar Otomatis 5 Menit Idle**: Setelah 5 menit tanpa aktivitas (baik saat aplikasi terbuka maupun saat kembali dari latar belakang), layar otomatis terkunci dan meminta **PIN 6 digit** tanpa mengeluarkan sesi Gmail. Dilengkapi jeda tunggu 60 detik setelah 5 kali salah input, sinkronisasi hash PIN antar perangkat, serta pengaturan/reset PIN 6 digit di menu **Pengaturan > Pengguna**.
- **Sinkronisasi Data Real-Time Multi-Device Antar Perangkat (Firebase Firestore & Room)**:
  - Sinkronisasi dua arah real-time (`FirestoreSyncManager`) yang menghubungkan penyimpanan lokal SQLite Room dengan Cloud Firebase Firestore untuk seluruh modul (Servis HP, Stok Sparepart, Transaksi Kasir POS, Direktori Pelanggan, Teknisi, Pre-Order, Permintaan Barang, dan Catatan).
  - Pemasangan **Real-Time Snapshot Listeners** pada seluruh koleksi dokumen di cloud sehingga perubahan data di Perangkat 1 (tambah servis baru, update status servis, penjualan kasir/pemotongan stok, atau tambah pelanggan) langsung terupdate secara instan di Perangkat 2 dalam hitungan detik tanpa perlu restart aplikasi.
  - Skema ID dokumen anti-tabrakan (`SRV-...`, `INV-...`, SKU, nomor telepon) dan *Foreign Key Safety Resolver* untuk mencegah duplikasi serta error SQLite antar perangkat.
  - Heartbeat sesi live (`device_sessions`) yang mendeteksi dan menampilkan jumlah perangkat toko yang sedang aktif secara transparan (mendukung kolaborasi hingga 10+ user/perangkat).
  - Tombol **"Sinkronkan Sekarang (Multi-Device)"** dan indikator live status koneksi di menu **Pengaturan > Database & Backup**.
  - **Indikator 1 Simbol Status Sinkronisasi (Top Bar & Pengaturan)**: Ikon awan tunggal yang selalu tampil di bilah atas dengan 4 warna penanda real-time (**kuning** berdenyut saat sinkronisasi berjalan, **hijau** saat aktif & berhasil, **merah** saat gagal, dan **hitam** saat perangkat offline beserta sinkronisasi otomatis saat kembali online). Ketuk ikon untuk melihat detail status, waktu sinkronisasi terakhir, legenda warna, dan tombol sinkronisasi cepat.
- **Filter Periode & Toggle Servis Diambil (Servis & Kasir)**:
  - Tombol filter **Hari Ini**, **Minggu Ini** (dihitung mulai hari **Senin**), **Bulan Ini**, dan **Semua** pada tabel **Servis** dan **Riwayat Transaksi Kasir**, dengan tampilan default **Hari Ini**.
  - Tombol **Tampilkan Servis Diambil** pada halaman **Servis** dengan kondisi default **tersembunyi** (menampilkan jumlah servis berstatus *Diambil* dalam periode yang dipilih).
- **Dukungan Multi-Device & Cloud Database (Firebase Firestore & Auth)**:
  - Integrasi cloud database **Firebase Firestore** dan **Firebase Authentication** untuk mendukung akses multi-device secara real-time (mendukung kolaborasi hingga 10+ user/perangkat toko secara bersamaan).
  - Kartu indikator status **"Cloud Database (Firebase) - Terhubung (Aktif)"** di menu **Pengaturan > Database & Backup** yang menampilkan Project ID, Database ID, dan status multi-device secara transparan.
  - Keamanan zero-trust melalui `firestore.rules` dan konfigurasi `google-services.json` yang terprovisi otomatis.
  - Tampilan keranjang belanja di Kasir POS kini dimuat dalam **Full Screen** (layar penuh).
  - Menampilkan **harga satuan** dan **total harga** (`harga x qty`) per item dalam keranjang.
  - Tombol **Kosongkan Keranjang** untuk membersihkan seluruh item sekaligus dan tombol **Hapus Item** untuk menghapus item spesifik.
  - Tombol **Sticky Check Out** di bagian bawah layar penuh yang selalu melekat (`sticky`) dengan total keseluruhan belanja real-time.
  - Pembuatan **QR Code** (mengarah ke Portal Web Tracking Online / Bot Telegram Deep-Link / URL Kustom) dan **Barcode 1D Code-128** (`SRV-...`) pada detail tiket servis, kartu tracking siap bagikan, dan struk tanda terima/nota digital.
  - **Portal Web Tracking Online (GitHub Pages)**: Publikasi otomatis portal web responsif & feed `tickets.json` tersanitasi setiap kali status servis berubah, lengkap dengan lini masa progres, biaya, DP/sisa, estimasi selesai, garansi, dan tombol WhatsApp/Telegram toko.
  - **Tampilan Ganda Portal Web GitHub & Bot Telegram**: Link **Portal Web (GitHub Pages)** dan **Bot Telegram** kini sama-sama dicantumkan pada detail tiket, struk digital/cetak, kartu QR, pratinjau Pengaturan Tracking Online, pesan WhatsApp (`{link_tracking}`, `{link_web}`, `{link_telegram}`), serta balasan/notifikasi Bot Telegram.
  - **Telegram Deep-Link Tracking**: Scan QR berformat `t.me/<bot>?start=<kode>` langsung menampilkan status perbaikan di Telegram sekaligus mendaftarkan notifikasi pembaruan status.
  - Pencarian kode tiket `SRV-` di daftar servis serta tab pengaturan **`Tracking Online`** untuk konfigurasi mode dan publikasi portal.
- **Aturan Dokumentasi Proyek**: Menambahkan panduan wajib pencatatan pekerjaan selesai (`WORK_LOG.md`) dan pembaruan log fitur (`CHANGELOG.md`) di `PROJECT_RULES.md`.
- **Sparepart Dari Toko Lain di Data Servis**: Dukungan menambah sparepart eksternal/toko lain lengkap dengan **harga beli**, **harga jual**, dan **jumlah (qty)** pada data servis dan rincian checkout tanpa memotong stok inventaris toko.
- **Transaksi Servis & Pelanggan Fleksibel**:
  - Tambah pelanggan baru kini diperbolehkan tanpa nomor HP.
  - Tambah transaksi servis baru diperbolehkan tanpa memilih pelanggan terdaftar dan otomatis tercatat sebagai **`Umum`**.
- **Bot Telegram Layanan Pelanggan**: Polling otomatis bot Telegram untuk melayani pelanggan terkait cek status servisan, estimasi biaya & waktu pengerjaan, jam buka, lokasi, informasi garansi, serta pengiriman notifikasi update status servis otomatis.
- **Aktifkan / Nonaktifkan User**: Admin dapat menonaktifkan akun pengguna (seperti kasir/teknisi) sehingga akun nonaktif tidak dapat masuk atau membuka aplikasi.
- **Alarm Pengingat Berkelanjutan**: Catatan & pengingat kini membunyikan suara dan getar terus-menerus maksimal 3 menit hingga dihentikan pengguna.

### Diubah
- **Kartu Pendapatan & Laba Dashboard Periode Bulan Ini**: Kartu ringkasan pendapatan (`BentoRevenueCard`) dan kartu rincian pendapatan/laba di halaman **Laporan** kini menghitung omset, biaya modal, laba bersih, dan margin laba khusus periode bulan berjalan (disertai keterangan nama bulan berjalan).
- **Dropdown Status pada Edit Detail Servis**: Menyembunyikan status **`Diambil`** dari dropdown **Status Perbaikan** pada form edit servis sehingga status `Diambil` hanya ditetapkan melalui proses pengambilan/pembayaran di **Kasir**.
- **Login Menggunakan Akun Google (Gmail) Khusus Email Terdaftar**: Halaman login, layar kunci sesi, dialog **Ganti Akun**, dan kunci akses **Pengaturan** kini memakai tombol **Masuk dengan Google** (Firebase Authentication + Jetpack Credential Manager). Hanya **Owner** (`itiga.gt@gmail.com`, selalu memiliki akses Admin penuh dan tidak dapat dihapus/dinonaktifkan) serta email Gmail yang sudah ditambahkan & berstatus **Aktif** di **Pengaturan > Pengguna** yang bisa masuk — daftar akun ikut tersinkronisasi antar perangkat melalui Cloud Firestore. Email yang belum terdaftar otomatis ditolak.
- **Halaman Login Diaktifkan Kembali**: Menghapus *auto-login* otomatis saat aplikasi dibuka sehingga halaman **Login** selalu tampil terlebih dahulu setiap kali aplikasi dijalankan.
- **Backup Otomatis GitHub Menjadi Harian Terjadwal**: Mengubah auto-backup database (`.db`) ke GitHub dari jeda 2 menit setiap perubahan data menjadi terjadwal otomatis **1x sehari** (default pukul **22:00**, jam dapat diubah langsung melalui menu **Pengaturan > Database & Backup**). Jadwal tetap aktif setelah perangkat restart dan otomatis mengejar backup jika waktu hari tersebut terlewat (backup manual kapan saja tetap tersedia).
- **Mode Pembayaran Servis di Kasir**: Saat membayar transaksi dari menu Servis (`pendingRepair`), katalog sparepart (beserta bar pencarian/urutan dan tombol keranjang kosong) disembunyikan dan rincian biaya servis langsung ditampilkan secara terbuka agar kasir fokus pada tagihan servis.

### Diperbaiki
- **Tab Aktif Terreset Saat Rotasi Layar**: State tab aktif (`selectedTab`) kini disimpan dengan `rememberSaveable` dan `MainActivity` menangani perubahan konfigurasi orientasi/ukuran layar (`configChanges`) agar halaman yang sedang dibuka tidak kembali ke tab Kasir saat layar diputar.
- **Error Build KSP `AWT-EventQueue-0` NullPointerException**: Memperbarui KSP ke versi `2.3.6` dan menambahkan mode `-Djava.awt.headless=true` pada Gradle JVM agar kompilasi di lingkungan headless berjalan lancar.
- **Sesi Login Google Tidak Tersimpan Saat Buka Ulang Aplikasi**: Aplikasi kini otomatis memulihkan sesi akun Gmail yang sudah login ketika dibuka kembali lewat ikon menu HP (dengan tetap memverifikasi status aktif/izin akun secara aman) serta tidak lagi mengeluarkan pengguna secara otomatis setelah 5 menit tidak aktif.
- **Kolom PIN di Edit Pengguna**: Tidak lagi menampilkan teks acak (hasil enkripsi/hash PIN) yang membuat kolom terkunci saat mengedit akun di **Pengaturan > Pengguna**. Kolom PIN kini tampil kosong sebagai opsi **PIN Baru 4-Digit (Opsional)** dengan tombol lihat/sembunyikan PIN — biarkan kosong untuk tetap memakai PIN lama, atau ketik 4 angka baru untuk menggantinya.
- **Sinkronisasi Multi-Device (Instalasi Baru Kosong & Hapus Permanen)**:
  - Menghapus pengisian otomatis data contoh (`seedSampleData`) pada instalasi baru agar perangkat baru selalu mulai dalam keadaan kosong (kecuali akun login default lokal) dan tidak mengunggah data contoh ke database cloud.
  - Memperbaiki bug data yang sudah dihapus muncul kembali setelah sinkronisasi dengan menjadikan `FirestoreSyncManager` singleton bersama, menyimpan *tombstone* penghapusan secara persisten, menjalankan hapus tertunda & penarikan *tombstone* dari server sebelum listener aktif, memproses `DocumentChange.Type.REMOVED`, menyertakan penghapusan `transactions` pada reset database, serta menyinkronkan aksi catatan dari AI Asisten.
  - Menjaga konsistensi ID dokumen (termasuk sanitasi karakter `/` dan pembersihan ID lama saat mengubah nomor HP pelanggan, SKU sparepart, atau nama teknisi) agar tidak menimbulkan duplikat saat sinkronisasi.
  - **Hapus Data & Reset Database Cloud**: Menyelaraskan deploy ulang rules Firestore ke database utama, menghapus dokumen satuan beserta duplikat ber-ID lama lewat pencocokan field kunci secara atomik (`WriteBatch`), mengosongkan koleksi langsung di server saat **Reset Database** (termasuk dokumen yang sudah tidak ada di lokal), serta menampilkan indikator proses dan pesan sukses/error cloud secara langsung.
  - **Hapus Data Muncul Lagi Saat Sinkronkan Manual**: Menghubungkan aksi simpan & hapus pada halaman **Stok Sparepart** (`InventoryViewModel`), **Pelanggan** (`CustomerViewModel`), dan **Daftar Belanja / Pre-Order / Permintaan Barang** (`ShoppingViewModel`) langsung ke `FirestoreSyncManager`, memastikan tombol **Sinkronkan Sekarang** menunggu proses hapus selesai sebelum menarik data, memakai pencocokan hapus yang tidak peka huruf besar/kecil maupun format nomor HP/spasi, menjaga masa tenggang *tombstone* lokal, serta menampilkan pesan konfirmasi hasil sinkronisasi di menu Pengaturan.
- **Portal Web Tracking GitHub Pages (Error 404 & Repository Baru)**:
  - Menjaga kolom **Repository Publik Portal** tetap tampil dan tersimpan walaupun opsi gunakan Token PAT dari Backup GitHub diaktifkan, serta mencegah reset input teks saat mengganti ke repository baru.
  - Mendukung publikasi otomatis ke **repository baru** (termasuk repo baru yang masih kosong, branch default non-`main`, dan pengunggahan otomatis `index.html` + `.nojekyll` apabila belum ada di repo baru).
  - Mengaktifkan dan menyelaraskan konfigurasi **GitHub Pages** secara otomatis melalui GitHub Pages REST API saat menerbitkan portal, termasuk menyimpan `html_url` resmi dari GitHub dan validasi repository Private vs Public.
  - Menambahkan tombol **`Cek Status Web & Perbaiki Error 404`** di pengaturan **`Tracking Online`** untuk mendeteksi penyebab 404, mengaktifkan Pages bila belum aktif, dan memverifikasi status live HTTP 200 OK pada `index.html` maupun `tickets.json`.
- **Checkout Kasir dari Servis Selesai**:
  - Mengatasi bug perhitungan ganda sparepart toko lain dari data servis yang memicu pesan error `"Kurang bayar Rp ..."`.
  - Memvalidasi `customerId` dan `repairRecordId` (termasuk ID `0` atau pelanggan `Umum` / terhapus) untuk mencegah error `SQLiteConstraintException: FOREIGN KEY constraint failed`.
  - Mereset sisa input diskon/nominal bayar dari transaksi sebelumnya saat membuka atau membatalkan tagihan servis, menambah toleransi pembulatan pembayaran, serta mencegah klik ganda pada tombol proses bayar.

### Dihapus
- **Backup / Sinkronisasi Google Sheets**: Menghapus fitur sinkronisasi & backup Google Sheets beserta UI pengaturannya, pengelola API/Apps Script, dan dependensi terkait di proyek.
- **Tab Estimasi Harga di Laporan**: Menghapus menu/sub-tab *Estimasi Harga* dari halaman Laporan (`Ringkasan`, `Keuangan (SAK)`, dan `Grafik & Detail` tetap aktif).

---

## Daftar Fitur Aplikasi Terkini

1. **Manajemen Servis HP (`Servis`) & Tracking Online**
   - Pencatatan servis masuk dengan pelacakan status lengkap (`Antri`, `Diagnosa`, `Konfirmasi`, `Disetujui`, `Dikerjakan`, `Selesai`, `Diambil`, `Dibatalkan`, `Tidak Bisa`) dan pencarian cepat berdasarkan kode tiket `SRV-`, nomor HP, atau IMEI.
   - **QR Code & Barcode 1D (Code-128)** pada detail servis, kartu tracking digital siap bagikan, serta struk tanda terima dan nota servis untuk pelacakan status online pelanggan via Portal Web (GitHub Pages), Bot Telegram Deep-Link, atau URL kustom.
   - Dukungan pelanggan terdaftar maupun pelanggan **`Umum`** tanpa harus mengisi data pelanggan.
   - Pemilihan sparepart dari inventaris toko maupun **Sparepart Dari Toko Lain** (harga beli, harga jual, jumlah), biaya jasa, DP, estimasi biaya/waktu selesai, tingkat kesulitan & poin teknisi, serta masa garansi.
   - Integrasi langsung ke Kasir POS saat status `Servis Selesai` atau Servis Cepat.

2. **Kasir POS Terintegrasi (`Kasir`)**
   - Penjualan sparepart retail dari katalog inventaris (pencarian, pengurutan, keranjang belanja).
   - Checkout pembayaran servis (dengan tampilan khusus bebas katalog saat membayar servis, penyesuaian biaya jasa/part toko lain/biaya lainnya, potongan diskon, DP otomatis, metode Tunai/Transfer/E-Wallet/Kartu, status Lunas atau Piutang/Bon, serta pengurangan stok atomik).
   - Struk digital modern (`ReceiptRenderer`, dengan QR & link tracking untuk transaksi servis) lengkap dengan opsi simpan gambar ke galeri dan bagikan teks struk, riwayat transaksi terfilter, edit transaksi (Admin), dan void/pembatalan dengan pengembalian stok otomatis.

3. **Inventaris & Belanja (`Inventaris` & `Belanja`)**
   - Manajemen stok sparepart (SKU, modal, harga jual, lokasi rak, peringatan stok kritis).
   - Manajemen daftar belanja restock, Pre-Order (`PreOrder` dengan struk digital modern), dan permintaan barang (`RequestedItem`).

4. **Pelanggan (`Pelanggan`)**
   - Direktori pelanggan dengan nomor HP opsional, riwayat servis, dan akumulasi poin loyalitas otomatis dari transaksi.

5. **Laporan & Analitik (`Laporan` & Laporan Web Terenkripsi)**
   - **Ringkasan Dashboard**: Servis aktif, stok kritis, omset & profit bersih bulan berjalan, performa teknisi.
   - **Keuangan (SAK)**: Laporan laba rugi, aset inventaris, kas & piutang, serta ringkasan saran finansial.
   - **Grafik & Detail**: Analisis tren keuangan dan volume servis harian, bulanan, tahunan, maupun rentang kustom. *(Tab Estimasi Harga telah dihapus dari Laporan).*
   - **Laporan Web Terenkripsi (Admin)**: Publikasi manual agregat laporan terenkripsi **PBKDF2 + AES-256-GCM** (`laporan.json` / `laporan.html`) ke GitHub Pages tanpa data pribadi pelanggan.

6. **Catatan & Pengingat Alarm (`Catatan`)**
   - Pembuatan catatan & jadwal pengingat prioritas dengan layanan alarm suara dan getar berkelanjutan hingga 3 menit sampai dimatikan pengguna.

7. **AI Asisten (`AI Asisten`)**
   - Asisten AI terhubung konteks database toko untuk diagnosa kerusakan, saran restock, analisis performa toko, dan eksekusi aksi catatan/pengingat.
   - Mendukung berbagai penyedia AI dan **API Key Custom** (Firebase Gemini, Groq, Gemini REST, OpenAI, Anthropic, OpenRouter, DeepSeek, serta OpenAI-compatible seperti Z.AI/GLM) dengan deteksi model otomatis serta pembersihan riwayat chat lama otomatis.

8. **Layanan Pelanggan Bot Telegram (`Setting` -> Bot Telegram)**
   - Layanan pelanggan otomatis via Telegram (`/cek`, `/estimasi`, `/jambuka`, `/lokasi`, `/garansi`) yang otomatis mengikuti provider & model AI aktif di aplikasi, simulator respons, notifikasi progres servis otomatis, serta pembersihan log dan langganan tiket lama.

9. **Manajemen Pengguna, Keamanan & Pengaturan (`Setting`)**
   - Multi-role user (**Admin**, **Kasir**, **Teknisi**) dengan izin akses granular per modul, PIN login 6-digit & kunci sesi otomatis, serta kontrol **aktifkan/nonaktifkan user**.
   - Pengaturan profil toko & footer nota, **Tracking Online** (Portal Web GitHub Pages, Bot Telegram Deep-Link, URL kustom, pratinjau QR/Barcode, serta penerbitan manual **Laporan Web Terenkripsi** khusus Admin), backup/restore file `.db`, ekspor/impor CSV, Auto Backup GitHub, dan log audit aktivitas. *(Integrasi backup Google Sheets telah dihapus).*

10. **Sinkronisasi Cloud Real-Time Multi-Device (Firebase Firestore)**
    - Sinkronisasi dua arah instan antar perangkat (hingga 10 perangkat/pengguna aktif): data servis, kasir, stok sparepart, pelanggan, teknisi, pre-order, permintaan barang, dan catatan langsung seragam di semua perangkat saat ditambah, diubah, maupun dihapus.
    - Instalasi baru selalu dimulai tanpa data contoh agar langsung siap menerima data asli dari cloud tanpa duplikasi.
    - Dilengkapi penanda hapus (*tombstone*) persisten agar data terhapus tidak muncul kembali saat sinkronisasi, tombol **"Sinkronkan Sekarang"**, deteksi jumlah perangkat aktif real-time, dan proteksi integritas data offline-first.
