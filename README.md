# DropLink

**Drop. Connect. Transfer.** Kirim file, foto, video, dan teks antara laptop dan browser HP melalui Wi-Fi atau hotspot yang sama. Laptop menjalankan aplikasi Swing dan server HTTP. Semua aset web disajikan dari laptop. Kedua perangkat bisa digunakan tanpa internet.

**[Unduh DropLink.jar](https://github.com/reyvarvar/DropLink/raw/refs/heads/main/dist/DropLink.jar)** lalu jalankan `java -jar DropLink.jar` dari folder unduhan dengan Java 17 atau lebih baru.

## Menjalankan aplikasi

Gunakan **JDK 17 atau lebih baru** dengan modul `java.desktop` dan `jdk.httpserver`. Jalankan perintah dari direktori proyek. Aplikasi desktop membutuhkan sesi grafis.

**Linux atau macOS**

```sh
mkdir -p out dist
find src -name '*.java' > sources.txt
javac --release 17 -encoding UTF-8 -d out @sources.txt
java -cp out:resources droplink.Main
```

**Windows CMD**

```bat
if not exist out mkdir out
if not exist dist mkdir dist
(for /r src %f in (*.java) do @echo "%f") > sources.txt
javac --release 17 -encoding UTF-8 -d out @sources.txt
java -cp "out;resources" droplink.Main
```

Dalam file batch CMD, tulis `%%f` untuk variabel loop.

**Windows PowerShell**

```powershell
New-Item -ItemType Directory -Force out,dist | Out-Null
$sources = Get-ChildItem src -Recurse -Filter *.java
javac --release 17 -encoding UTF-8 -d out $sources.FullName
java -cp 'out;resources' droplink.Main
```

**Build dan jalankan executable JAR** setelah kompilasi, pada semua platform.

```sh
jar --create --file dist/DropLink.jar --main-class droplink.Main -C out droplink -C resources web
java -jar dist/DropLink.jar
```

**Pengujian** dari root proyek setelah kompilasi. Windows memakai `"out;resources"` sebagai classpath pada perintah kedua.

```sh
javac --release 17 -encoding UTF-8 -cp out -d out tests/DropLinkTest.java
java -ea -Xmx64m -cp out:resources DropLinkTest
```

Suite membuat direktori sementara, menggunakan HTTP Client JDK, memeriksa byte hasil transfer dengan SHA-256, lalu membersihkan data pengujian.

## Laptop ke laptop dengan Java Swing

Jalankan JAR di kedua laptop pada jaringan lokal yang sama. Di laptop host, pilih file di **Send Files** dan tekan **Mulai sesi**. Untuk menerima kiriman, aktifkan **Izinkan unggah dari perangkat lain** di Settings sebelum memulai sesi.

Di laptop kedua, buka **Laptop lain**, tempel alamat host, masukkan kode sesi, lalu tekan **Hubungkan**. Pilih file di daftar dan tekan **Ambil file** untuk menyimpannya di folder penerimaan laptop ini. Gunakan **Kirim file…** untuk mengunggah file ke host. **Segarkan daftar** menampilkan perubahan pilihan host. **Kirim teks salinan** dan **Salin teks dari sesi** menghubungkan clipboard kedua laptop saat kode akses aktif. Tekan **Putuskan** setelah selesai.

Kedua aplikasi desktop menggunakan Swing dan HTTP bawaan JDK. HTML, CSS, dan JavaScript melayani perangkat yang bergabung lewat browser, termasuk HP.

## Demo laptop dan HP

1. Sambungkan kedua perangkat ke Wi-Fi atau hotspot yang sama. Di **Settings**, centang **Izinkan unggah dari perangkat lain** dan simpan jika ingin menerima file di laptop. Lokasi awal adalah `Downloads/DropLink` jika folder Downloads tersedia, atau `DropLink` di home pengguna.
2. Di **Send Files**, pilih atau tarik file. Klik **Mulai sesi** di Send Files. Pindai QR dengan kamera HP atau buka alamat HTTP yang tampil, lalu masukkan kode sesi jika diminta. Setelah muncul **Browser terhubung**, pilih **Terima → Unduh** di HP.
3. Di HP, pilih **Terima** untuk mengunduh satu file atau ZIP. Di **Kirim**, tekan **Pilih foto atau video** untuk membuka pemilih media sistem atau **Pilih file** untuk dokumen. Periksa daftar lalu tekan **Kirim ke desktop**. Hanya item yang dipilih akan dibaca.
4. Di laptop, buka **Receive Files** untuk membuka file yang sudah tersimpan. Home menampilkan progres aktif. **History** menyimpan hasil transfer lokal. Status *Completed* pada unduhan berarti server selesai mengirim byte.
5. Untuk teks, buka **Clipboard** di kedua perangkat. Tempel teks di salah satu perangkat, tekan **Bagikan teks**, lalu tekan **Salin** di perangkat tujuan. Teks terakhir diperbarui selama sesi aktif. Pada HTTP, browser dapat meminta pengguna menekan lama untuk menempel atau menyalin. Clipboard maksimum 64 KiB, memerlukan kode akses, disimpan dalam memori, dan dikosongkan saat sesi berakhir.
6. Tekan **Hentikan sesi** saat selesai. Untuk mengganti port, izin, atau folder, hentikan sesi dan simpan perubahan di Settings. Ctrl+O memilih file dan Ctrl+L menyalin alamat sesi.

## Koneksi dan keamanan

Pilih adapter IPv4 Wi-Fi atau hotspot yang terhubung ke HP di Settings. Port awal 8080. Jika sudah terpakai, Home menampilkan port alternatif aktual. **Test Local Server** memeriksa HTTP dari laptop. Untuk masalah koneksi antarperangkat, periksa alamat, izin Java pada firewall jaringan privat, dan pengaturan isolasi klien pada Wi-Fi tamu. Hotspot pribadi juga bisa digunakan.

Gunakan jaringan tepercaya. HTTP lokal membawa file, kode, cookie sesi, dan teks clipboard tanpa enkripsi. Semua perangkat yang berhasil masuk ke sesi dapat melihat teks terakhir yang dibagikan. Kode acak dan cookie HttpOnly/SameSite membatasi akses. Lima kegagalan autentikasi memblokir percobaan dari IP tersebut sampai jendela satu menit berakhir. Pengguna dapat menonaktifkan kode untuk berbagi file pada jaringan tepercaya. Clipboard hanya tersedia pada sesi berkode.

Server mengalirkan file dengan buffer 64 KiB dan membatasi jumlah transfer aktif. Unggahan dimatikan secara default. File unggahan menjalani validasi nama dan batas byte, ditulis ke file sementara, lalu dipindahkan setelah lengkap. Duplikat memperoleh nama baru. File unduhan berasal dari daftar pilihan desktop dan dikirim sebagai attachment. Pengaturan dan riwayat berada di `~/.droplink`. Aplikasi mendukung file individual dan ZIP dari pilihan file. Koneksi menggunakan alamat atau salin link.

## Struktur dan PBO

```text
src/droplink/
  Main.java
  model/      Transfer, IncomingTransfer, OutgoingTransfer
  service/    TransferManager
  network/    LocalServer, NetworkUtils, DesktopClient
  storage/    LocalStorage
  ui/         MainFrame, TransferPanel, PeerPanel
resources/web/  index.html, style.css, app.js
tests/          DropLinkTest.java
```

Kelas abstrak `Transfer` mengelola siklus hidup, jumlah byte, dan waktu secara terenkapsulasi. Kedua subclass menentukan arah transfer. `TransferManager` mengelola keduanya melalui tipe dasar yang sama. `LocalServer` menangani sesi, izin, streaming dan ZIP pada executor terbatas. `MainFrame` menggunakan CardLayout dan membaca progres pada event dispatch thread.
