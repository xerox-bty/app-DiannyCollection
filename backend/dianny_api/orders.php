<?php
declare(strict_types=1);
require_once __DIR__ . '/config.php';

try {
    $pdo = get_pdo();
    $method = $_SERVER['REQUEST_METHOD'];

    if ($method === 'GET') {
        $customers = $pdo->query('SELECT id_pelanggan, nama_pelanggan, nomor_wa FROM pelanggan ORDER BY nama_pelanggan ASC')->fetchAll();
        foreach ($customers as &$c) {
            $c['id_pelanggan'] = (int)$c['id_pelanggan'];
        }

        $orders = $pdo->query(
            "SELECT o.id_pesanan, o.kode_pesanan, o.id_pelanggan,
                    COALESCE(pl.nama_pelanggan, 'Pembeli Baru') AS nama_pelanggan,
                    COALESCE(pl.nomor_wa, '') AS nomor_wa,
                    o.id_pengguna, o.status_pesanan, o.ekspedisi, o.alamat,
                    o.metode_bayar, o.total_harga, o.catatan,
                    UNIX_TIMESTAMP(o.waktu_dibuat) * 1000 AS waktu_dibuat_ms,
                    UNIX_TIMESTAMP(o.waktu_diperbarui) * 1000 AS waktu_diperbarui_ms
             FROM pesanan o
             LEFT JOIN pelanggan pl ON pl.id_pelanggan = o.id_pelanggan
             ORDER BY o.waktu_diperbarui DESC, o.id_pesanan DESC"
        )->fetchAll();

        $itemStmt = $pdo->prepare(
            'SELECT id_item, id_pesanan, id_varian, nama_produk, warna, ukuran, harga_satuan, jumlah
             FROM item_pesanan WHERE id_pesanan = ? ORDER BY id_item ASC'
        );

        foreach ($orders as &$o) {
            $o['id_pesanan'] = (int)$o['id_pesanan'];
            $o['id_pelanggan'] = $o['id_pelanggan'] !== null ? (int)$o['id_pelanggan'] : null;
            $o['id_pengguna'] = (int)$o['id_pengguna'];
            $o['total_harga'] = (int)$o['total_harga'];
            $o['waktu_dibuat_ms'] = (int)$o['waktu_dibuat_ms'];
            $o['waktu_diperbarui_ms'] = (int)$o['waktu_diperbarui_ms'];

            $itemStmt->execute([$o['id_pesanan']]);
            $items = $itemStmt->fetchAll();
            foreach ($items as &$it) {
                $it['id_item'] = (int)$it['id_item'];
                $it['id_pesanan'] = (int)$it['id_pesanan'];
                $it['id_varian'] = (int)$it['id_varian'];
                $it['harga_satuan'] = (int)$it['harga_satuan'];
                $it['jumlah'] = (int)$it['jumlah'];
            }
            $o['items'] = $items;
        }

        send_json([
            'success' => true,
            'customers' => $customers,
            'orders' => $orders,
        ]);
    }

    if ($method === 'POST') {
        $body = get_json_body();
        $action = (string)($body['action'] ?? 'create');

        if ($action === 'create') {
            $kodePesanan = trim((string)($body['kode_pesanan'] ?? ''));
            $namaPelanggan = trim((string)($body['nama_pelanggan'] ?? ''));
            $nomorWa = normalize_wa((string)($body['nomor_wa'] ?? ''));
            $idPengguna = max(1, (int)($body['id_pengguna'] ?? 1));
            $ekspedisi = $body['ekspedisi'] ?? 'J&T Express (Reguler)';
            $alamat = isset($body['alamat']) && trim((string)$body['alamat']) !== '' ? trim((string)$body['alamat']) : null;
            $metodeBayar = $body['metode_bayar'] ?? 'Belum dipilih';
            $items = is_array($body['items'] ?? null) ? $body['items'] : [];

            if ($namaPelanggan === '' || strlen($nomorWa) < 10 || count($items) === 0) {
                send_json(['success' => false, 'message' => 'Data pembeli, nomor WA valid, dan minimal 1 item wajib diisi.'], 400);
            }

            $pdo->beginTransaction();

            $findCust = $pdo->prepare('SELECT id_pelanggan FROM pelanggan WHERE nomor_wa = ? LIMIT 1');
            $findCust->execute([$nomorWa]);
            $custId = $findCust->fetchColumn();
            if ($custId === false) {
                $insCust = $pdo->prepare('INSERT INTO pelanggan (nama_pelanggan, nomor_wa) VALUES (?, ?)');
                $insCust->execute([$namaPelanggan, $nomorWa]);
                $custId = (int)$pdo->lastInsertId();
            } else {
                $custId = (int)$custId;
                $updCust = $pdo->prepare('UPDATE pelanggan SET nama_pelanggan = ? WHERE id_pelanggan = ?');
                $updCust->execute([$namaPelanggan, $custId]);
            }

            if ($kodePesanan === '') {
                $count = (int)$pdo->query('SELECT COUNT(*) FROM pesanan')->fetchColumn();
                $kodePesanan = '#DC-0' . (412 + $count + 1);
            }

            $totalHarga = 0;
            $resolvedItems = [];
            $findVarById = $pdo->prepare('SELECT v.id_varian, v.jumlah_stok, p.nama_produk, v.warna, v.ukuran, p.harga FROM varian_produk v INNER JOIN produk p ON p.id_produk = v.id_produk WHERE v.id_varian = ? LIMIT 1');
            $findVarByMeta = $pdo->prepare('SELECT v.id_varian, v.jumlah_stok, p.nama_produk, v.warna, v.ukuran, p.harga FROM varian_produk v INNER JOIN produk p ON p.id_produk = v.id_produk WHERE LOWER(p.nama_produk) = LOWER(?) AND LOWER(v.warna) = LOWER(?) AND LOWER(v.ukuran) = LOWER(?) LIMIT 1');

            foreach ($items as $it) {
                $qty = max(1, (int)($it['jumlah'] ?? 1));
                $row = null;
                if (!empty($it['id_varian'])) {
                    $findVarById->execute([(int)$it['id_varian']]);
                    $row = $findVarById->fetch() ?: null;
                }
                if ($row === null && !empty($it['nama_produk'])) {
                    $findVarByMeta->execute([
                        (string)$it['nama_produk'],
                        (string)($it['warna'] ?? 'Marun'),
                        (string)($it['ukuran'] ?? 'M'),
                    ]);
                    $row = $findVarByMeta->fetch() ?: null;
                }
                if ($row === null) {
                    $pdo->rollBack();
                    send_json(['success' => false, 'message' => 'Varian produk tidak ditemukan di MySQL.'], 404);
                }
                if ((int)$row['jumlah_stok'] < $qty) {
                    $pdo->rollBack();
                    send_json(['success' => false, 'message' => "Stok {$row['nama_produk']} ({$row['ukuran']}) tidak mencukupi."], 409);
                }
                $unitPrice = (int)($it['harga_satuan'] ?? $row['harga']);
                $totalHarga += $unitPrice * $qty;
                $resolvedItems[] = [
                    'id_varian' => (int)$row['id_varian'],
                    'nama_produk' => (string)$row['nama_produk'],
                    'warna' => (string)$row['warna'],
                    'ukuran' => (string)$row['ukuran'],
                    'harga_satuan' => $unitPrice,
                    'jumlah' => $qty,
                ];
            }

            $insOrder = $pdo->prepare(
                'INSERT INTO pesanan (kode_pesanan, id_pelanggan, id_pengguna, status_pesanan, ekspedisi, alamat, metode_bayar, total_harga)
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?)'
            );
            $insOrder->execute([$kodePesanan, $custId, $idPengguna, 'siap_dicek', $ekspedisi, $alamat, $metodeBayar, $totalHarga]);
            $orderId = (int)$pdo->lastInsertId();

            $insItem = $pdo->prepare(
                'INSERT INTO item_pesanan (id_pesanan, id_varian, nama_produk, warna, ukuran, harga_satuan, jumlah)
                 VALUES (?, ?, ?, ?, ?, ?, ?)'
            );
            $decStock = $pdo->prepare('UPDATE varian_produk SET jumlah_stok = jumlah_stok - ? WHERE id_varian = ?');
            $insHist = $pdo->prepare(
                'INSERT INTO riwayat_stok (id_varian, id_pengguna, id_pesanan, jenis_perubahan, jumlah, keterangan)
                 VALUES (?, ?, ?, ?, ?, ?)'
            );

            foreach ($resolvedItems as $ri) {
                $insItem->execute([$orderId, $ri['id_varian'], $ri['nama_produk'], $ri['warna'], $ri['ukuran'], $ri['harga_satuan'], $ri['jumlah']]);
                $decStock->execute([$ri['jumlah'], $ri['id_varian']]);
                $insHist->execute([$ri['id_varian'], $idPengguna, $orderId, 'keluar', $ri['jumlah'], "Pesanan $kodePesanan"]);
            }

            $pdo->commit();
            send_json(['success' => true, 'id_pesanan' => $orderId, 'kode_pesanan' => $kodePesanan, 'total_harga' => $totalHarga]);
        }

        if ($action === 'update_status') {
            $kodePesanan = trim((string)($body['kode_pesanan'] ?? ''));
            $newStatus = trim((string)($body['status_pesanan'] ?? ''));
            $idPengguna = max(1, (int)($body['id_pengguna'] ?? 1));
            $allowed = ['draft', 'siap_dicek', 'menunggu_balasan', 'terkonfirmasi', 'dibatalkan'];

            if ($kodePesanan === '' || !in_array($newStatus, $allowed, true)) {
                send_json(['success' => false, 'message' => 'kode_pesanan atau status_pesanan tidak valid.'], 400);
            }

            $pdo->beginTransaction();
            $sel = $pdo->prepare('SELECT id_pesanan, status_pesanan FROM pesanan WHERE kode_pesanan = ? LIMIT 1');
            $sel->execute([$kodePesanan]);
            $order = $sel->fetch();
            if (!$order) {
                $pdo->rollBack();
                send_json(['success' => false, 'message' => 'Pesanan tidak ditemukan.'], 404);
            }

            $orderId = (int)$order['id_pesanan'];
            $oldStatus = (string)$order['status_pesanan'];

            if ($oldStatus !== $newStatus) {
                $upd = $pdo->prepare('UPDATE pesanan SET status_pesanan = ? WHERE id_pesanan = ?');
                $upd->execute([$newStatus, $orderId]);

                if ($newStatus === 'dibatalkan' && $oldStatus !== 'draft') {
                    $itemsStmt = $pdo->prepare('SELECT id_varian, jumlah FROM item_pesanan WHERE id_pesanan = ?');
                    $itemsStmt->execute([$orderId]);
                    $items = $itemsStmt->fetchAll();

                    $incStock = $pdo->prepare('UPDATE varian_produk SET jumlah_stok = jumlah_stok + ? WHERE id_varian = ?');
                    $insHist = $pdo->prepare(
                        'INSERT INTO riwayat_stok (id_varian, id_pengguna, id_pesanan, jenis_perubahan, jumlah, keterangan)
                         VALUES (?, ?, ?, ?, ?, ?)'
                    );
                    foreach ($items as $it) {
                        $incStock->execute([(int)$it['jumlah'], (int)$it['id_varian']]);
                        $insHist->execute([(int)$it['id_varian'], $idPengguna, $orderId, 'batal_pesanan', (int)$it['jumlah'], "Batal pesanan $kodePesanan"]);
                    }
                }
            }

            $pdo->commit();
            send_json(['success' => true, 'kode_pesanan' => $kodePesanan, 'status_pesanan' => $newStatus]);
        }

        if ($action === 'update_shipping') {
            $kodePesanan = trim((string)($body['kode_pesanan'] ?? ''));
            $ekspedisi = isset($body['ekspedisi']) && trim((string)$body['ekspedisi']) !== '' ? trim((string)$body['ekspedisi']) : null;
            $alamat = isset($body['alamat']) && trim((string)$body['alamat']) !== '' ? trim((string)$body['alamat']) : null;
            $metodeBayar = isset($body['metode_bayar']) && trim((string)$body['metode_bayar']) !== '' ? trim((string)$body['metode_bayar']) : null;

            $upd = $pdo->prepare('UPDATE pesanan SET ekspedisi = ?, alamat = ?, metode_bayar = ? WHERE kode_pesanan = ?');
            $upd->execute([$ekspedisi, $alamat, $metodeBayar, $kodePesanan]);
            send_json(['success' => true, 'kode_pesanan' => $kodePesanan]);
        }

        send_json(['success' => false, 'message' => 'Action tidak dikenal.'], 400);
    }

    send_json(['success' => false, 'message' => 'Method tidak didukung.'], 405);
} catch (Throwable $e) {
    if (isset($pdo) && $pdo->inTransaction()) {
        $pdo->rollBack();
    }
    send_json(['success' => false, 'message' => $e->getMessage()], 500);
}
