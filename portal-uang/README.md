# Fix Pro - Uang (Portal Laporan Hanya Baca)

Portal laporan keuangan statis berbasis HTML/CSS/JS + Firebase JS SDK untuk membaca data `transactions` dan `cash_drawer_sessions` secara **hanya baca**.

## Cara Menggunakan

1. Buka `index.html`, lalu isi bagian konfigurasi di atas `<script type="module">`:
   - `OWNER_EMAIL`: email Google pemilik yang diizinkan masuk.
   - `firebaseConfig`: salin dari Firebase Console (Project Settings → Web App).
2. Database Firestore sudah diarahkan ke:
   `ai-studio-android-servishp-25c455cb-8158-4fd1-8c81-222ab104180e`
3. Tambahkan domain tempat portal ini di-host (atau `localhost` saat uji lokal) ke **Authentication → Settings → Authorized domains** di Firebase Console, lalu aktifkan provider **Google**.
4. Jalankan melalui server HTTP statis (misalnya `npx serve portal-uang`, `python3 -m http.server -d portal-uang 8080`, atau host di GitHub Pages / Firebase Hosting / Netlify). Login Google popup memerlukan HTTP/HTTPS, bukan `file://`.

## Catatan

- Semua perhitungan tanggal menggunakan zona waktu **Asia/Jakarta (WIB)**.
- Semua query Firestore selalu dibatasi rentang tanggal.
- Portal ini tidak melakukan operasi tulis atau hapus apa pun dan tidak mengubah `firestore.rules`.
