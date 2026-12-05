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

Jalankan JAR di kedua laptop pada jaringan lokal yang sama. Di laptop host, klik **Pilih file untuk dibagikan**. Sesi dimulai setelah file dipilih. Untuk menerima kiriman selama sesi ini, buka **Terima → Terima kiriman dari HP**.

Di laptop kedua, buka **Lainnya → Laptop lain**, tempel alamat host, masukkan kode sesi, lalu tekan **Hubungkan**. Pilih file di daftar dan tekan **Ambil file** untuk menyimpannya di folder penerimaan laptop ini. Gunakan **Kirim file…** untuk mengunggah file ke host. **Segarkan daftar** menampilkan perubahan pilihan host. **Kirim teks salinan** dan **Salin teks dari sesi** menghubungkan clipboard kedua laptop saat kode akses aktif. Tekan **Putuskan** setelah selesai.

Kedua aplikasi desktop menggunakan Swing dan HTTP bawaan JDK. HTML, CSS, dan JavaScript melayani perangkat yang bergabung lewat browser, termasuk HP.

## Demo laptop dan HP

1. Sambungkan laptop dan HP ke Wi-Fi atau hotspot yang sama. Di layar awal laptop, klik **Pilih file untuk dibagikan** atau tarik file ke kotak. QR dan kode akses langsung muncul.
2. Pindai QR dengan kamera HP. Buka tautannya, masukkan kode jika diminta, lalu tekan **Unduh** di samping nama file.
3. Untuk arah sebaliknya, klik **Terima → Terima kiriman dari HP** di laptop. Di HP buka **Kirim**, pilih file atau foto, lalu tekan **Kirim ke desktop**. Izin ini berlaku sampai sesi selesai. Lokasi awal adalah `Downloads/DropLink` jika Downloads tersedia, atau `DropLink` di home pengguna.
4. Klik **Selesai berbagi** untuk menutup koneksi dan mengosongkan daftar pilihan. File asli tetap tersimpan. Menu **Lainnya** memuat clipboard, koneksi laptop lain, riwayat, pengaturan dan status jaringan. Ctrl+O membuka pemilih file.

## Koneksi dan keamanan

Pilih adapter IPv4 Wi-Fi atau hotspot yang terhubung ke HP di **Lainnya → Pengaturan**. Port awal 8080. Jika sudah terpakai, alamat sesi menampilkan port alternatif aktual. **Test Local Server** memeriksa HTTP dari laptop. Untuk masalah koneksi antarperangkat, periksa alamat, izin Java pada firewall jaringan privat, dan pengaturan isolasi klien pada Wi-Fi tamu. Hotspot pribadi juga bisa digunakan.

**Router tanpa internet:** laptop dan HP cukup tersambung ke LAN yang sama. Di HP, pilih **Tetap terhubung** jika Wi-Fi dianggap tidak memiliki internet. Buka alamat lengkap `http://` dari layar laptop. Setelah berganti router saat sesi berjalan, akhiri sesi dan pilih ulang file agar QR memakai alamat baru.

Jika tes di laptop gagal, jalankan `ipconfig` di Windows dan cocokkan IPv4 adapter Wi-Fi (atau Ethernet yang menuju router) dengan alamat sesi. Pilih adapter itu di **Lainnya → Pengaturan**. Jika tes di laptop berhasil tetapi HP tetap menunggu, coba matikan data seluler sementara, gunakan Wi-Fi utama, lalu periksa isolasi klien pada router dan izin Java di Windows Firewall untuk profil jaringan privat.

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
