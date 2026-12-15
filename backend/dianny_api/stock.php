<?php
declare(strict_types=1);
require_once __DIR__ . '/auth_middleware.php';

try {
    $authUser = requireAuth();
    $pdo = get_pdo();
    $method = $_SERVER['REQUEST_METHOD'];

    if ($method === 'GET') {
        $rows = $pdo->query(
            'SELECT v.id_varian, p.id_produk, p.kode_produk, p.nama_produk, k.nama_kategori,
                    v.warna, v.ukuran, p.harga, v.jumlah_stok, p.batas_stok_menipis
             FROM varian_produk v
             INNER JOIN produk p ON p.id_produk = v.id_produk
             INNER JOIN kategori k ON k.id_kategori = p.id_kategori
             WHERE p.aktif = 1 AND v.aktif = 1
             ORDER BY v.jumlah_stok ASC, p.nama_produk ASC'
        )->fetchAll();

        foreach ($rows as &$r) {
            $r['id_varian'] = (int)$r['id_varian'];
            $r['id_produk'] = (int)$r['id_produk'];
            $r['harga'] = (int)$r['harga'];
            $r['jumlah_stok'] = (int)$r['jumlah_stok'];
            $r['batas_stok_menipis'] = (int)$r['batas_stok_menipis'];
        }
        send_json(['success' => true, 'variants' => $rows]);
    }

    if ($method === 'POST') {
        $body = get_json_body();
        $idVarian = (int)($body['id_varian'] ?? 0);
        $kodeProduk = trim((string)($body['kode_produk'] ?? ''));
        $warna = trim((string)($body['warna'] ?? ''));
        $ukuran = trim((string)($body['ukuran'] ?? ''));
        $jumlah = (int)($body['jumlah'] ?? 0);
        $idPengguna = (int)$authUser['id_pengguna'];
        $keterangan = trim((string)($body['keterangan'] ?? "Restok manual +$jumlah pcs"));

        if ($jumlah <= 0) {
            send_json(['success' => false, 'message' => 'Jumlah restok harus lebih dari 0.'], 400);
        }

        $pdo->beginTransaction();

        if ($idVarian <= 0 && $kodeProduk !== '') {
            $find = $pdo->prepare(
                'SELECT v.id_varian FROM varian_produk v
                 INNER JOIN produk p ON p.id_produk = v.id_produk
                 WHERE p.kode_produk = ? AND LOWER(v.warna) = LOWER(?) AND LOWER(v.ukuran) = LOWER(?) LIMIT 1'
            );
            $find->execute([$kodeProduk, $warna, $ukuran]);
            $idVarian = (int)($find->fetchColumn() ?: 0);
        }

        if ($idVarian <= 0) {
            $pdo->rollBack();
            send_json(['success' => false, 'message' => 'Varian produk tidak ditemukan.'], 404);
        }

        $upd = $pdo->prepare('UPDATE varian_produk SET jumlah_stok = jumlah_stok + ? WHERE id_varian = ?');
        $upd->execute([$jumlah, $idVarian]);

        $ins = $pdo->prepare(
            'INSERT INTO riwayat_stok (id_varian, id_pengguna, id_pesanan, jenis_perubahan, jumlah, keterangan)
             VALUES (?, ?, NULL, ?, ?, ?)'
        );
        $ins->execute([$idVarian, $idPengguna, 'masuk', $jumlah, $keterangan]);

        $sel = $pdo->prepare('SELECT jumlah_stok FROM varian_produk WHERE id_varian = ?');
        $sel->execute([$idVarian]);
        $newStock = (int)$sel->fetchColumn();

        $pdo->commit();
        send_json(['success' => true, 'id_varian' => $idVarian, 'jumlah_stok' => $newStock]);
    }

    send_json(['success' => false, 'message' => 'Method tidak didukung.'], 405);
} catch (Throwable $e) {
    if (isset($pdo) && $pdo->inTransaction()) {
        $pdo->rollBack();
    }
    send_server_error($e, 'Gagal memproses data stok.');
}
