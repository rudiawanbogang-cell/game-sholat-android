GAME SHOLAT REAL-LIFE — PROYEK ANDROID NATIVE
================================================

Isi paket:
- Source code aplikasi Android native berbasis Kotlin.
- Tampilan Android XML (bukan WebView).
- Layanan lokasi foreground agar pemantauan dapat berjalan saat aplikasi tidak di layar.
- Workflow GitHub Actions untuk membangun APK tanpa memasang Android Studio di komputer.

CARA MENDAPATKAN APK TANPA ANDROID STUDIO
-----------------------------------------
1. Buat akun GitHub jika belum punya: https://github.com
2. Buat repository baru, misalnya: game-sholat-android.
3. Ekstrak ZIP ini di komputer.
4. Upload seluruh isi folder proyek ke repository GitHub (termasuk folder .github).
5. Buka tab Actions pada repository.
6. Pilih "Build Android APK", lalu klik "Run workflow".
7. Setelah proses selesai (status hijau), buka hasil workflow tersebut.
8. Pada bagian Artifacts, unduh "GameSholat-debug-apk".
9. Ekstrak ZIP artifact; di dalamnya ada app-debug.apk.
10. Kirim APK ke HP Android dan pasang. Android mungkin meminta izin "Install unknown apps".

CATATAN PENTING
---------------
- APK hasil workflow adalah APK debug untuk uji coba, belum ditandatangani sebagai rilis Play Store.
- Minimum Android: 8.0 (API 26). Target SDK: 35.
- Saat pertama dibuka, berikan izin lokasi presisi dan notifikasi.
- Pemantauan menggunakan foreground service dengan notifikasi tetap.
- Kinerja GPS di dalam bangunan, di antara gedung tinggi, atau di area masjid dapat tidak akurat.
- Sumber data jadwal: Aladhan API (method=20, seperti kode awal).
- Sumber data masjid: OpenStreetMap Overpass; nama wilayah: Nominatim.
- Koneksi internet diperlukan untuk mengambil jadwal dan data masjid.
- Poin dan klaim harian disimpan lokal di perangkat.

PERLU DIUJI SEBELUM DIGUNAKAN SEBAGAI SISTEM POIN RESMI
------------------------------------------------------
Logika radius 20 meter sangat ketat untuk GPS HP. GPS biasa dapat meleset lebih dari 20 meter.
Aplikasi ini merupakan versi awal untuk pengujian. Lakukan uji lapangan pada beberapa HP,
dan jangan jadikan poin sebagai bukti mutlak kehadiran tanpa verifikasi tambahan.

Perlu diperhatikan pula bahwa Android dapat membatasi layanan lokasi karena optimasi baterai.
Jika pemantauan terhenti, izinkan aplikasi berjalan tanpa optimasi baterai pada pengaturan Android.
