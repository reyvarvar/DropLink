# DropLink

**Drop. Connect. Transfer.** Kirim file, foto, video, dan teks antara laptop dan browser HP melalui Wi-Fi atau hotspot yang sama. Laptop menjalankan aplikasi Swing dan server HTTP. Semua aset web disajikan dari laptop. Kedua perangkat bisa digunakan tanpa internet.

**[Unduh DropLink.jar](https://github.com/reyvarvar/DropLink/raw/refs/heads/main/dist/DropLink.jar)** lalu jalankan `java -jar DropLink.jar` dari folder unduhan dengan Java 17 atau lebih baru.

Untuk presentasi PBO, buka [peta materi RPS dan alur satu transfer](#peta-materi-rps).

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

**Clipboard otomatis antar-laptop.** Gunakan versi terbaru di kedua laptop dan mulai sesi dengan kode akses. Di laptop host, buka **Lainnya → Clipboard** dan centang **Sinkronkan teks yang saya salin selama sesi ini**. Di laptop kedua, hubungkan lewat **Lainnya → Laptop lain**, lalu centang pilihan yang sama. Salin teks baru di satu laptop dan tempelkan di laptop lain setelah sekitar satu detik. Teks yang sudah ada sebelum mode aktif dilewati. Hanya perubahan teks hingga 64 KiB yang dikirim. Semua laptop yang ikut sinkronisasi di sesi tersebut dapat menerimanya, termasuk jika isi salinan berupa kata sandi. Lepas centang untuk berhenti. Memutuskan koneksi atau mengakhiri sesi juga mematikan mode. Clipboard manual pada browser HP tetap terpisah.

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

## Peta materi RPS

Contoh untuk responsi: **satu file dikirim dari HP ke laptop**. Buka tab **Terima** di laptop, izinkan kiriman, lalu unggah satu file dari HP. Setelah namanya muncul di laptop, telusuri tiga bagian kode berikut.

1. **Objek apa yang dibuat?** Di `LocalServer.upload()`, temukan `Transfer t = new IncomingTransfer(name,length,x::close)`. Satu permintaan unggah menghasilkan satu objek. `Transfer` adalah tipe variabelnya dan `IncomingTransfer` adalah kelas objek yang dibuat. [LocalServer.java](src/droplink/jaringan/LocalServer.java)
2. **Siapa yang menjaga progres?** Di `Transfer.copy()`, setiap kali sejumlah byte berhasil ditulis, objek menambah `bytes`. GUI membaca progres lewat `bytes()`. Setelah file sementara berhasil dipindahkan ke nama akhirnya, server memanggil `complete()` untuk mencatat lokasi dan status akhir. [Transfer.java](src/droplink/pbo/Transfer.java)
3. **Mengapa riwayat menampilkan Received?** `TransferManager.finish(t)` meneruskan objek ke `LocalStorage.record(Transfer t)`. Saat kode riwayat memanggil `t.direction()`, Java menjalankan implementasi milik objek tersebut. Coba unduh file dari laptop ke HP. Kode riwayat yang sama kini mencatat `Sent` karena server membuat `OutgoingTransfer`. [IncomingTransfer.java](src/droplink/pbo/IncomingTransfer.java) · [OutgoingTransfer.java](src/droplink/pbo/OutgoingTransfer.java) · [LocalStorage.java](src/droplink/io/LocalStorage.java)

### Struktur source

```text
src/droplink/
  Main.java       Titik masuk aplikasi desktop
  pbo/            Kelas abstrak Transfer dan dua subclass untuk arah transfer
  teks/           FileNames untuk validasi dan pengolahan String
  koleksi/        TransferManager untuk daftar file dan kumpulan transfer aktif
  io/             LocalStorage untuk pengaturan dan riwayat
  gui/            Jendela Swing, panel transfer, QR, dan aksi pengguna
  jaringan/       Server HTTP, klien laptop, dan pemilihan jaringan
tests/            DropLinkTest.java untuk pengujian dengan assertion
resources/web/    Halaman yang dibuka oleh browser HP
```

### Materi per pertemuan

| Pertemuan | Materi RPS | Contoh yang bisa ditunjukkan saat demo |
|---|---|---|
| 1 | OOP Introduction | Satu objek transfer menggabungkan data dan perilaku. Ia menyimpan jumlah byte dan menghitung kecepatan lewat `speed()`. [Transfer](src/droplink/pbo/Transfer.java) |
| 2 | Class & Object | Bandingkan deklarasi kelas `IncomingTransfer` dengan pemanggilan konstruktornya di `upload()`. Unggah dua file untuk menjelaskan mengapa masing-masing punya ID dan progres sendiri. [IncomingTransfer](src/droplink/pbo/IncomingTransfer.java) · [LocalServer](src/droplink/jaringan/LocalServer.java) |
| 3 | Java Variables | Di `copy()`, `int n` adalah jumlah byte yang baru dibaca, sedangkan field `long bytes` menyimpan akumulasi pada objek. Tipe `long` mengakomodasi ukuran di atas batas `int`. [Transfer](src/droplink/pbo/Transfer.java) |
| 4 | Inheritance | `IncomingTransfer extends Transfer` mewarisi `copy()` dan `complete()`. Konstruktornya memanggil `super(...)` untuk mengisi data dasar transfer. [IncomingTransfer](src/droplink/pbo/IncomingTransfer.java) |
| 5 | Encapsulation | Field `status` bersifat `private`. Pemanggil membaca lewat `status()`. Metode `complete()` memeriksa pembatalan sebelum menetapkan status selesai. [Transfer](src/droplink/pbo/Transfer.java) |
| 6 | Polymorphism | Di `record(Transfer t)`, panggilan `t.direction()` menghasilkan `Received` atau `Sent` sesuai objek saat program berjalan. [LocalStorage](src/droplink/io/LocalStorage.java) |
| 7 | Abstraction | Kelas abstrak `Transfer` menyediakan implementasi streaming bersama dan mendeklarasikan `abstract String direction()`. Setiap subclass konkret harus menyediakan arah transfer. [Transfer](src/droplink/pbo/Transfer.java) |
| 8 | String | Jika `Laporan.pdf` sudah ada, `numbered("Laporan.pdf", 1)` mencari titik terakhir dengan `lastIndexOf` dan menyusun `Laporan (1).pdf` dengan `substring`. [FileNames](src/droplink/teks/FileNames.java) |
| 9 | Generics & Collections | `Map<UUID, Transfer>` mengikat ID dengan objek transfer aktif. `active()` mengembalikan `List<Transfer>` untuk dibaca GUI tanpa membuka map untuk diubah dari luar. [TransferManager](src/droplink/koleksi/TransferManager.java) |
| 10 | Exceptions & Assertions | `FileNames.validate()` melempar `IllegalArgumentException` untuk nama yang tidak valid. Pengujian mengirim nama berbahaya dan menggunakan `assert ok : label` untuk memeriksa respons HTTP 400. Jalankan dengan `-ea`. [FileNames](src/droplink/teks/FileNames.java) · [DropLinkTest](tests/DropLinkTest.java) |
| 11 | Java IO | `upload()` membuka stream menuju file sementara dengan *try-with-resources*. `Transfer.copy()` memindahkan isinya bertahap dengan buffer 64 KiB. [LocalServer](src/droplink/jaringan/LocalServer.java) · [Transfer](src/droplink/pbo/Transfer.java) |
| 12–13 | Java GUI | Mulai di `Main.main()`, lalu buka `MainFrame.send()`. Tombol pilih file memanggil `choose()`, yang membuka `JFileChooser`. Ini menghubungkan komponen Swing, event klik, dan file yang dipilih pengguna. [Main](src/droplink/Main.java) · [MainFrame](src/droplink/gui/MainFrame.java) |
| 14 | Multithreading | Di `MainFrame.addFiles()`, `SwingWorker.doInBackground()` memeriksa file dan `done()` memperbarui tampilan di event dispatch thread. Pada sisi HTTP, `LocalServer` memakai executor untuk melayani beberapa permintaan, dan semaphore membatasi jumlah transfer aktif. [MainFrame](src/droplink/gui/MainFrame.java) · [LocalServer](src/droplink/jaringan/LocalServer.java) |
