# Aturan Proyek — Servis HP & POS

Aturan wajib ini berlaku setiap kali selesai mengerjakan tugas atau perubahan pada aplikasi **Servis HP & POS**.

## Aturan Setelah Selesai Mengerjakan Tugas

1. **Catat Pekerjaan yang Selesai (`WORK_LOG.md`)**
   - Setiap tugas, perbaikan bug, atau penambahan fitur yang telah selesai dikerjakan dan diverifikasi **wajib** dicatat ke dalam berkas `/WORK_LOG.md`.
   - Format entri minimal mencakup:
     - **Tanggal & Waktu** pengerjaan
     - **Permintaan / Judul Tugas**
     - **Ringkasan Perubahan** (apa yang diubah/ditambahkan/dihapus)
     - **Area / Komponen Terdampak**
     - **Status Verifikasi** (hasil kompilasi/pengujian)

2. **Perbarui Log Fitur Aplikasi Terkini (`CHANGELOG.md`)**
   - Setiap perubahan yang memengaruhi perilaku, tampilan, atau kapabilitas aplikasi **wajib** dicatat di `/CHANGELOG.md`.
   - Pisahkan entri menggunakan kategori yang jelas (`Ditambahkan`, `Diubah`, `Diperbaiki`, `Dihapus`).
   - Pastikan bagian **Daftar Fitur Aplikasi Terkini** di `/CHANGELOG.md` selalu sinkron dengan kondisi aktual fitur yang aktif di aplikasi (fitur baru ditambahkan, fitur yang diubah diperbarui, dan fitur yang dihapus dikeluarkan dari daftar aktif).

## Checklist Penutup Sebelum Melaporkan Selesai
- [ ] Perubahan kode sudah dikompilasi/diverifikasi tanpa error (`compile_applet` jika menyentuh kode aplikasi).
- [ ] Entri baru sudah ditambahkan ke `/WORK_LOG.md`.
- [ ] Riwayat & daftar fitur aktif di `/CHANGELOG.md` sudah diperbarui.
