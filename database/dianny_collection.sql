-- ============================================================================
-- Database: dianny_collection
-- Proyek  : Aplikasi Mobile Pengelolaan Penjualan & Persediaan Dianny Collection
-- Target  : MySQL / MariaDB (XAMPP phpMyAdmin)
-- Catatan : Mengikuti ERD 8 tabel + revisi constraint, BIGINT harga, status
--           dibatalkan/draft, UNIQUE(id_produk, warna, ukuran), dan relasi
--           riwayat_stok -> pesanan.
-- ============================================================================

CREATE DATABASE IF NOT EXISTS dianny_collection
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE dianny_collection;

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS riwayat_stok;
DROP TABLE IF EXISTS item_pesanan;
DROP TABLE IF EXISTS pesanan;
DROP TABLE IF EXISTS pelanggan;
DROP TABLE IF EXISTS varian_produk;
DROP TABLE IF EXISTS produk;
DROP TABLE IF EXISTS kategori;
DROP TABLE IF EXISTS pengguna;
SET FOREIGN_KEY_CHECKS = 1;

-- 1. Tabel Kategori
CREATE TABLE kategori (
    id_kategori   INT AUTO_INCREMENT PRIMARY KEY,
    nama_kategori VARCHAR(100) NOT NULL,
    CONSTRAINT uq_kategori_nama UNIQUE (nama_kategori)
) ENGINE=InnoDB;

-- 2. Tabel Pengguna (Dipetakan via uid_firebase dari Firebase Auth)
CREATE TABLE pengguna (
    id_pengguna  INT AUTO_INCREMENT PRIMARY KEY,
    uid_firebase VARCHAR(128) NOT NULL,
    nama         VARCHAR(100) NOT NULL,
    email        VARCHAR(150) NOT NULL,
    hp           VARCHAR(25) NULL,
    peran        ENUM('owner', 'admin') NOT NULL DEFAULT 'admin',
    aktif        BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_pengguna_uid UNIQUE (uid_firebase),
    CONSTRAINT uq_pengguna_email UNIQUE (email)
) ENGINE=InnoDB;

-- 3. Tabel Produk
CREATE TABLE produk (
    id_produk          INT AUTO_INCREMENT PRIMARY KEY,
    kode_produk        VARCHAR(50) NOT NULL,
    nama_produk        VARCHAR(150) NOT NULL,
    id_kategori        INT NOT NULL,
    harga              BIGINT NOT NULL,
    path_foto          VARCHAR(255) NULL,
    batas_stok_menipis INT NOT NULL DEFAULT 3,
    aktif              BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_produk_kode UNIQUE (kode_produk),
    CONSTRAINT chk_produk_harga CHECK (harga >= 0),
    CONSTRAINT chk_produk_batas CHECK (batas_stok_menipis >= 0),
    CONSTRAINT fk_produk_kategori
        FOREIGN KEY (id_kategori) REFERENCES kategori(id_kategori)
        ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB;

-- 4. Tabel Varian Produk
CREATE TABLE varian_produk (
    id_varian   INT AUTO_INCREMENT PRIMARY KEY,
    id_produk   INT NOT NULL,
    warna       VARCHAR(50) NOT NULL,
    ukuran      VARCHAR(30) NOT NULL,
    jumlah_stok INT NOT NULL DEFAULT 0,
    aktif       BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_varian_kombinasi UNIQUE (id_produk, warna, ukuran),
    CONSTRAINT chk_varian_stok CHECK (jumlah_stok >= 0),
    CONSTRAINT fk_varian_produk
        FOREIGN KEY (id_produk) REFERENCES produk(id_produk)
        ON UPDATE CASCADE ON DELETE CASCADE
) ENGINE=InnoDB;

-- 5. Tabel Pelanggan
CREATE TABLE pelanggan (
    id_pelanggan   INT AUTO_INCREMENT PRIMARY KEY,
    nama_pelanggan VARCHAR(120) NOT NULL,
    nomor_wa       VARCHAR(25) NOT NULL,
    CONSTRAINT uq_pelanggan_wa UNIQUE (nomor_wa)
) ENGINE=InnoDB;

-- 6. Tabel Pesanan
CREATE TABLE pesanan (
    id_pesanan       INT AUTO_INCREMENT PRIMARY KEY,
    kode_pesanan     VARCHAR(30) NOT NULL,
    id_pelanggan     INT NULL,
    id_pengguna      INT NOT NULL,
    status_pesanan   ENUM('draft', 'siap_dicek', 'menunggu_balasan', 'terkonfirmasi', 'dibatalkan')
                     NOT NULL DEFAULT 'siap_dicek',
    ekspedisi        VARCHAR(100) NULL,
    alamat           VARCHAR(255) NULL,
    metode_bayar     VARCHAR(100) NULL,
    total_harga      BIGINT NOT NULL DEFAULT 0,
    catatan          VARCHAR(255) NULL,
    waktu_dibuat     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    waktu_diperbarui DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_pesanan_kode UNIQUE (kode_pesanan),
    CONSTRAINT chk_pesanan_total CHECK (total_harga >= 0),
    CONSTRAINT fk_pesanan_pelanggan
        FOREIGN KEY (id_pelanggan) REFERENCES pelanggan(id_pelanggan)
        ON UPDATE CASCADE ON DELETE SET NULL,
    CONSTRAINT fk_pesanan_pengguna
        FOREIGN KEY (id_pengguna) REFERENCES pengguna(id_pengguna)
        ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB;

-- 7. Tabel Item Pesanan (Menyimpan snapshot nama, varian, & harga saat transaksi)
CREATE TABLE item_pesanan (
    id_item      INT AUTO_INCREMENT PRIMARY KEY,
    id_pesanan   INT NOT NULL,
    id_varian    INT NOT NULL,
    nama_produk  VARCHAR(150) NOT NULL,
    warna        VARCHAR(50) NOT NULL,
    ukuran       VARCHAR(30) NOT NULL,
    harga_satuan BIGINT NOT NULL,
    jumlah       INT NOT NULL,
    CONSTRAINT chk_item_harga CHECK (harga_satuan >= 0),
    CONSTRAINT chk_item_jumlah CHECK (jumlah > 0),
    CONSTRAINT fk_item_pesanan
        FOREIGN KEY (id_pesanan) REFERENCES pesanan(id_pesanan)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_item_varian
        FOREIGN KEY (id_varian) REFERENCES varian_produk(id_varian)
        ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB;

-- 8. Tabel Riwayat Stok (Audit trail masuk, keluar, koreksi, & batal pesanan)
CREATE TABLE riwayat_stok (
    id_riwayat      INT AUTO_INCREMENT PRIMARY KEY,
    id_varian       INT NOT NULL,
    id_pengguna     INT NOT NULL,
    id_pesanan      INT NULL,
    jenis_perubahan ENUM('masuk', 'keluar', 'koreksi', 'batal_pesanan') NOT NULL,
    jumlah          INT NOT NULL,
    keterangan      VARCHAR(255) NULL,
    waktu           DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_riwayat_jumlah CHECK (jumlah > 0),
    CONSTRAINT fk_riwayat_varian
        FOREIGN KEY (id_varian) REFERENCES varian_produk(id_varian)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_riwayat_pengguna
        FOREIGN KEY (id_pengguna) REFERENCES pengguna(id_pengguna)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_riwayat_pesanan
        FOREIGN KEY (id_pesanan) REFERENCES pesanan(id_pesanan)
        ON UPDATE CASCADE ON DELETE SET NULL
) ENGINE=InnoDB;

-- ============================================================================
-- DATA AWAL (SEED) DIANNY COLLECTION
-- ============================================================================

INSERT INTO kategori (nama_kategori) VALUES
('Pakaian Bali'),
('Kebaya'),
('Kaos'),
('Sandal'),
('Perlengkapan Ibadah');

INSERT INTO pengguna (uid_firebase, nama, email, peran, aktif) VALUES
('uid_admin_anni_01', 'Anni Sukartini', 'anni@diannycollection.id', 'admin', TRUE),
('uid_owner_dianny_01', 'Bu Dianny', 'dianny@diannycollection.id', 'owner', TRUE);

INSERT INTO produk (kode_produk, nama_produk, id_kategori, harga, path_foto, batas_stok_menipis, aktif) VALUES
('KBY-014', 'Kebaya Brokat Marun', 2, 185000, NULL, 3, TRUE),
('RSG-008', 'Rok Kebaya Songket', 2, 210000, NULL, 3, TRUE),
('SLD-003', 'Selendang Endek Bali', 1, 120000, NULL, 3, TRUE),
('SDL-007', 'Sandal Teplek Kulit', 4, 95000, NULL, 3, TRUE),
('KOS-012', 'Kaos Barong Bali', 3, 75000, NULL, 4, TRUE),
('IBD-011', 'Udeng Batik Hitam', 5, 45000, NULL, 3, TRUE);

INSERT INTO varian_produk (id_produk, warna, ukuran, jumlah_stok, aktif) VALUES
(1, 'Marun', 'S', 4, TRUE),
(1, 'Marun', 'M', 2, TRUE),
(1, 'Marun', 'L', 3, TRUE),
(1, 'Marun', 'XL', 0, TRUE),
(1, 'Hitam', 'M', 5, TRUE),
(2, 'Marun', 'M', 8, TRUE),
(2, 'Krem', 'L', 7, TRUE),
(3, 'Marun', 'All Size', 14, TRUE),
(3, 'Krem', 'All Size', 10, TRUE),
(4, 'Hitam', '38', 0, TRUE),
(4, 'Krem', '39', 0, TRUE),
(5, 'Hitam', 'L', 12, TRUE),
(5, 'Putih', 'M', 9, TRUE),
(6, 'Hitam', 'All Size', 2, TRUE);

INSERT INTO pelanggan (nama_pelanggan, nomor_wa) VALUES
('Made Sukarini', '6281234567890'),
('Ni Luh Ayu', '6285712345678'),
('Wayan Sri', '6281987654321'),
('Ketut Sari', '6281345678901');

INSERT INTO pesanan (kode_pesanan, id_pelanggan, id_pengguna, status_pesanan, ekspedisi, alamat, metode_bayar, total_harga, catatan) VALUES
('#DC-0412', 1, 1, 'siap_dicek', 'J&T Express (Reguler)', 'Jl. Raya Denpasar No. 45, Bali', 'Transfer Bank BCA', 305000, 'Keep saat live malam'),
('#DC-0413', 2, 1, 'menunggu_balasan', 'JNE Reguler', 'Jl. Gatot Subroto No. 12, Denpasar', 'Belum dipilih', 150000, NULL),
('#DC-0414', 3, 1, 'terkonfirmasi', 'SiCepat', 'Jl. Sunset Road No. 88, Badung', 'Transfer Bank BRI (Lunas)', 135000, NULL),
('#DC-0415', 4, 1, 'draft', NULL, NULL, NULL, 0, 'Draft komentar live belum lengkap');

INSERT INTO item_pesanan (id_pesanan, id_varian, nama_produk, warna, ukuran, harga_satuan, jumlah) VALUES
(1, 2, 'Kebaya Brokat Marun', 'Marun', 'M', 185000, 1),
(1, 8, 'Selendang Endek Bali', 'Marun', 'All Size', 120000, 1),
(2, 12, 'Kaos Barong Bali', 'Hitam', 'L', 75000, 2),
(3, 14, 'Udeng Batik Hitam', 'Hitam', 'All Size', 45000, 3);

INSERT INTO riwayat_stok (id_varian, id_pengguna, id_pesanan, jenis_perubahan, jumlah, keterangan) VALUES
(2, 1, 1, 'keluar', 1, 'Pesanan #DC-0412'),
(8, 1, 1, 'keluar', 1, 'Pesanan #DC-0412'),
(12, 1, 2, 'keluar', 2, 'Pesanan #DC-0413'),
(14, 1, 3, 'keluar', 3, 'Pesanan #DC-0414');

-- ============================================================================
-- CONTOH PERINTAH BACKUP & RESTORE (ADMINISTRASI BASIS DATA - XAMPP)
-- Backup : C:\xampp\mysql\bin\mysqldump.exe -u root dianny_collection > backup_dianny.sql
-- Restore: C:\xampp\mysql\bin\mysql.exe -u root dianny_collection < backup_dianny.sql
-- ============================================================================
