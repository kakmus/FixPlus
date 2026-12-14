# Aturan Proyek — Servis HP & POS

Aturan ini berlaku untuk pencatatan pekerjaan dan perubahan fitur pada aplikasi **Servis HP & POS**. Pencatatan ke `WORK_LOG.md` dan `CHANGELOG.md` **boleh dilakukan secara berkala 1 hari sekali** (dirangkum untuk seluruh pekerjaan pada hari berjalan, atau lebih cepat bila diminta).

## Aturan Pencatatan Pekerjaan & Perubahan

1. **Catat Pekerjaan yang Selesai (`WORK_LOG.md`)**
   - Tugas, perbaikan bug, atau penambahan fitur yang telah selesai dikerjakan dan diverifikasi dicatat ke dalam berkas `/WORK_LOG.md` secara berkala **1 hari sekali** (atau langsung saat diminta).
   - Format entri minimal mencakup:
     - **Tanggal & Waktu** pengerjaan
     - **Permintaan / Judul Tugas**
     - **Ringkasan Perubahan** (apa yang diubah/ditambahkan/dihapus)
     - **Area / Komponen Terdampak**
     - **Status Verifikasi** (hasil kompilasi/pengujian)

2. **Perbarui Log Fitur Aplikasi Terkini (`CHANGELOG.md`)**
   - Perubahan yang memengaruhi perilaku, tampilan, atau kapabilitas aplikasi dicatat di `/CHANGELOG.md` bersamaan dengan pencatatan berkala harian (atau saat diminta).
   - Pisahkan entri menggunakan kategori yang jelas (`Ditambahkan`, `Diubah`, `Diperbaiki`, `Dihapus`).
   - Pastikan bagian **Daftar Fitur Aplikasi Terkini** di `/CHANGELOG.md` selalu sinkron dengan kondisi aktual fitur yang aktif di aplikasi (fitur baru ditambahkan, fitur yang diubah diperbarui, dan fitur yang dihapus dikeluarkan dari daftar aktif).

## Checklist Penutup Sebelum Melaporkan Selesai
- [ ] Perubahan kode sudah dikompilasi/diverifikasi tanpa error (`compile_applet` jika menyentuh kode aplikasi).
- [ ] Jika sudah waktunya rekap harian (atau diminta), entri baru di `/WORK_LOG.md` serta riwayat & daftar fitur aktif di `/CHANGELOG.md` sudah diperbarui.
