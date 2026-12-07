# DropLink

DropLink berbagi file dan teks lewat jaringan lokal. Di laptop, kedua fitur bisa dipakai langsung dari aplikasi Java Swing. HP cukup memakai browser.

## Menjalankan

[Unduh DropLink.jar](https://github.com/reyvarvar/DropLink/raw/refs/heads/main/dist/DropLink.jar), lalu jalankan `java -jar DropLink.jar` dari folder unduhan dengan Java 17 atau lebih baru.

Untuk menjalankan dari source, buka PowerShell di folder proyek dengan JDK 17 atau lebih baru.

```powershell
New-Item -ItemType Directory -Force out, dist | Out-Null
$sources = (Get-ChildItem src -Recurse -Filter *.java).FullName
javac --release 17 -encoding UTF-8 -d out $sources
java -cp "out;resources" droplink.Main
```

Di Linux/macOS, ganti pemisah classpath `;` dengan `:`. Untuk membuat JAR setelah kompilasi, jalankan satu perintah berikut.

```sh
jar --create --file dist/DropLink.jar --main-class droplink.Main -C out droplink -C resources web
```

## Cara pakai

- **Laptop–HP.** Di laptop, buka **File Transfer** dan pilih file. Pindai QR dari HP, masukkan kode akses, lalu ketuk **Unduh**. Untuk arah sebaliknya, pilih **Terima file → Terima kiriman dari HP** di laptop, lalu buka **Kirim** di HP.
- **Laptop–laptop.** Jalankan DropLink di kedua laptop. Di host, pilih file atau buka **Clipboard Sharing → Jadi host → Mulai sesi** untuk berbagi teks saja. Di laptop kedua, pilih **Gabung ke laptop lain**, masukkan alamat dan kode dari host, lalu klik **Hubungkan**.
- **Clipboard.** Mode **Disabled** menyediakan salin manual. Pilih **Two-Way Sync** untuk saling berbagi teks atau **Broadcast Mode** agar hanya host yang mengirim. Di laptop penerima, centang opsi otomatis untuk langsung memakai Ctrl+V. Di HP, ketuk **Salin**.
- **Jaringan.** Sambungkan perangkat ke Wi-Fi atau hotspot yang sama. Internet bersifat opsional. Jika alamat host sulit dibuka, periksa pilihan adapter, izin firewall Java, dan isolasi klien di router.
- **Privasi.** Gunakan jaringan tepercaya karena koneksi HTTP lokal tanpa enkripsi. Selama sinkronisasi otomatis aktif, teks yang baru disalin bisa dibaca peserta sesi.

## Struktur proyek

```text
src/droplink/
  Main.java    titik masuk aplikasi
  gui/         jendela Swing, panel, tema, QR, dan sinkronisasi clipboard
  model/       transfer masuk dan keluar, daftar transfer, dan riwayat pesan
  koneksi/     server lokal, klien laptop, jaringan, dan pertukaran teks
  util/        penyimpanan lokal dan validasi nama file
resources/web/ halaman untuk browser HP
dist/          JAR aplikasi
```

## Peta materi RPS

| Pertemuan | Materi | Contoh di DropLink |
|---|---|---|
| 1 | Pengenalan PBO | Objek `Transfer` menyimpan progres dan menghitung kecepatan lewat `speed()`. |
| 2 | Class & Object | Setiap unggahan membuat objek `TransferMasuk` dengan ID dan progres sendiri. |
| 3 | Variabel Java | Di `copy()`, `int n` menyimpan ukuran satu pembacaan dan `long bytes` mencatat total yang sudah ditulis. |
| 4 | Inheritance | `TransferMasuk` dan `TransferKeluar` mewarisi `copy()` dari `Transfer`. |
| 5 | Encapsulation | Status transfer bersifat `private`. GUI membacanya lewat `status()`. |
| 6 | Polymorphism | Saat riwayat memanggil `t.direction()`, hasilnya mengikuti jenis objek yang dikirim ke `Penyimpanan.record()`. |
| 7 | Abstraction | Kelas abstrak `Transfer` menyediakan logika penyalinan. Tiap kelas turunan menentukan arah melalui `direction()`. |
| 8 | String | `ValidasiFile.numbered()` memisahkan ekstensi untuk membentuk nama seperti `Laporan (1).pdf`. |
| 9 | Generics & Collections | `DaftarTransfer` memakai `Map<UUID, Transfer>` untuk mencari transfer aktif berdasarkan ID. |
| 10 | Exceptions & Assertions | `ValidasiFile.validate()` melempar `IllegalArgumentException` untuk nama file yang tidak valid. Konstruktor `Transfer` memakai `assert` untuk memeriksa bahwa nama transfer terisi. Aktifkan dengan `java -ea -jar dist/DropLink.jar`. [ValidasiFile.java](src/droplink/util/ValidasiFile.java) · [Transfer.java](src/droplink/model/Transfer.java) |
| 11 | Java IO | `Transfer.copy()` membaca dari `InputStream` dan menulis ke `OutputStream` dengan buffer 64 KiB. |
| 12 | Java GUI | `MainFrame` menyusun jendela Swing untuk memilih file dan melihat progres. |
| 13 | Event GUI | Klik tombol pilih file memanggil `choose()` dan membuka `JFileChooser`. |
| 14 | Multithreading | `SwingWorker` memeriksa file di latar belakang dan memperbarui GUI di `done()`. Server memakai semaphore untuk membatasi transfer bersamaan. |
