<?php
declare(strict_types=1);
require_once __DIR__ . '/config.php';

try {
    $pdo = get_pdo();
    $method = $_SERVER['REQUEST_METHOD'];

    // Pastikan kolom fitur pelanggan terindikasi penipu selalu tersedia di MySQL
    $pelCols = [];
    foreach ($pdo->query("SHOW COLUMNS FROM pelanggan")->fetchAll() as $colRow) {
        $pelCols[strtolower((string)$colRow['Field'])] = true;
    }
    if (!isset($pelCols['status_pelanggan'])) {
        $pdo->exec("ALTER TABLE pelanggan ADD COLUMN status_pelanggan VARCHAR(30) NOT NULL DEFAULT 'normal' AFTER nomor_wa");
    }
    if (!isset($pelCols['catatan_pelanggan'])) {
        $pdo->exec("ALTER TABLE pelanggan ADD COLUMN catatan_pelanggan TEXT NULL AFTER status_pelanggan");
    }
    if (!isset($pelCols['total_sukses'])) {
        $pdo->exec("ALTER TABLE pelanggan ADD COLUMN total_sukses INT NOT NULL DEFAULT 0 AFTER catatan_pelanggan");
    }
    if (!isset($pelCols['total_batal'])) {
        $pdo->exec("ALTER TABLE pelanggan ADD COLUMN total_batal INT NOT NULL DEFAULT 0 AFTER total_sukses");
    }

    if ($method === 'GET') {
        $customers = $pdo->query(
            "SELECT pl.id_pelanggan, pl.nama_pelanggan, pl.nomor_wa,
                    COALESCE(pl.status_pelanggan, 'normal') AS status_pelanggan,
                    pl.catatan_pelanggan,
                    GREATEST(COALESCE(pl.total_sukses, 0), SUM(CASE WHEN o.status_pesanan = 'terkonfirmasi' THEN 1 ELSE 0 END)) AS total_sukses,
                    GREATEST(COALESCE(pl.total_batal, 0), SUM(CASE WHEN o.status_pesanan = 'dibatalkan' THEN 1 ELSE 0 END)) AS total_batal
             FROM pelanggan pl
             LEFT JOIN pesanan o ON o.id_pelanggan = pl.id_pelanggan
             GROUP BY pl.id_pelanggan, pl.nama_pelanggan, pl.nomor_wa, pl.status_pelanggan, pl.catatan_pelanggan, pl.total_sukses, pl.total_batal
             ORDER BY pl.nama_pelanggan ASC"
        )->fetchAll();
        foreach ($customers as &$c) {
            $c['id_pelanggan'] = (int)$c['id_pelanggan'];
            $c['status_pelanggan'] = (string)($c['status_pelanggan'] ?: 'normal');
            $c['catatan_pelanggan'] = $c['catatan_pelanggan'] !== null ? (string)$c['catatan_pelanggan'] : null;
            $c['total_sukses'] = (int)$c['total_sukses'];
            $c['total_batal'] = (int)$c['total_batal'];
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
            $checkUser = $pdo->prepare('SELECT id_pengguna FROM pengguna WHERE id_pengguna = ? LIMIT 1');
            $checkUser->execute([$idPengguna]);
            if ($checkUser->fetchColumn() === false) {
                $firstUser = $pdo->query('SELECT id_pengguna FROM pengguna ORDER BY id_pengguna ASC LIMIT 1')->fetchColumn();
                if ($firstUser !== false) {
                    $idPengguna = (int)$firstUser;
                }
            }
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
            $sel = $pdo->prepare('SELECT id_pesanan, id_pelanggan, status_pesanan FROM pesanan WHERE kode_pesanan = ? LIMIT 1');
            $sel->execute([$kodePesanan]);
            $order = $sel->fetch();
            if (!$order) {
                $pdo->rollBack();
                send_json(['success' => false, 'message' => 'Pesanan tidak ditemukan.'], 404);
            }

            $orderId = (int)$order['id_pesanan'];
            $custId = $order['id_pelanggan'] !== null ? (int)$order['id_pelanggan'] : null;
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

                if ($custId !== null && $custId > 0) {
                    $syncStats = $pdo->prepare(
                        "UPDATE pelanggan
                         SET total_sukses = (SELECT COUNT(*) FROM pesanan WHERE id_pelanggan = ? AND status_pesanan = 'terkonfirmasi'),
                             total_batal  = (SELECT COUNT(*) FROM pesanan WHERE id_pelanggan = ? AND status_pesanan = 'dibatalkan')
                         WHERE id_pelanggan = ?"
                    );
                    $syncStats->execute([$custId, $custId, $custId]);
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

        if ($action === 'update_order') {
            $kodePesanan = trim((string)($body['kode_pesanan'] ?? ''));
            $namaPelanggan = trim((string)($body['nama_pelanggan'] ?? ''));
            $nomorWa = normalize_wa((string)($body['nomor_wa'] ?? ''));
            $idPengguna = max(1, (int)($body['id_pengguna'] ?? 1));
            $ekspedisi = isset($body['ekspedisi']) && trim((string)$body['ekspedisi']) !== '' ? trim((string)$body['ekspedisi']) : null;
            $alamat = isset($body['alamat']) && trim((string)$body['alamat']) !== '' ? trim((string)$body['alamat']) : null;
            $metodeBayar = isset($body['metode_bayar']) && trim((string)$body['metode_bayar']) !== '' ? trim((string)$body['metode_bayar']) : null;
            $items = is_array($body['items'] ?? null) ? $body['items'] : [];

            if ($kodePesanan === '' || $namaPelanggan === '' || strlen($nomorWa) < 10 || count($items) === 0) {
                send_json(['success' => false, 'message' => 'Data edit pesanan tidak lengkap.'], 400);
            }

            $pdo->beginTransaction();
            $sel = $pdo->prepare('SELECT id_pesanan, status_pesanan, catatan FROM pesanan WHERE kode_pesanan = ? LIMIT 1');
            $sel->execute([$kodePesanan]);
            $order = $sel->fetch();
            if (!$order) {
                $pdo->rollBack();
                send_json(['success' => false, 'message' => 'Pesanan tidak ditemukan.'], 404);
            }

            $orderId = (int)$order['id_pesanan'];
            $status = (string)$order['status_pesanan'];
            $catatan = (string)($order['catatan'] ?? '');
            $isShipped = ($status === 'terkonfirmasi' && stripos($catatan, '[DIKIRIM]') !== false);
            if ($isShipped || $status === 'dibatalkan' || $status === 'draft') {
                $pdo->rollBack();
                send_json(['success' => false, 'message' => 'Pesanan sudah dikirim atau dibatalkan sehingga tidak dapat diedit.'], 409);
            }

            $oldItemsStmt = $pdo->prepare('SELECT id_varian, jumlah FROM item_pesanan WHERE id_pesanan = ?');
            $oldItemsStmt->execute([$orderId]);
            $oldQtyByVariant = [];
            foreach ($oldItemsStmt->fetchAll() as $oldRow) {
                $vid = (int)$oldRow['id_varian'];
                $oldQtyByVariant[$vid] = ($oldQtyByVariant[$vid] ?? 0) + (int)$oldRow['jumlah'];
            }

            $findVarById = $pdo->prepare('SELECT v.id_varian, v.jumlah_stok, p.nama_produk, v.warna, v.ukuran, p.harga FROM varian_produk v INNER JOIN produk p ON p.id_produk = v.id_produk WHERE v.id_varian = ? LIMIT 1');
            $findVarByMeta = $pdo->prepare('SELECT v.id_varian, v.jumlah_stok, p.nama_produk, v.warna, v.ukuran, p.harga FROM varian_produk v INNER JOIN produk p ON p.id_produk = v.id_produk WHERE LOWER(p.nama_produk) = LOWER(?) AND LOWER(v.warna) = LOWER(?) AND LOWER(v.ukuran) = LOWER(?) LIMIT 1');

            $totalHarga = 0;
            $resolvedItems = [];
            $newQtyByVariant = [];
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
                $vid = (int)$row['id_varian'];
                $newQtyByVariant[$vid] = ($newQtyByVariant[$vid] ?? 0) + $qty;
                $unitPrice = (int)($it['harga_satuan'] ?? $row['harga']);
                $totalHarga += $unitPrice * $qty;
                $resolvedItems[] = [
                    'id_varian' => $vid,
                    'nama_produk' => (string)$row['nama_produk'],
                    'warna' => (string)$row['warna'],
                    'ukuran' => (string)$row['ukuran'],
                    'harga_satuan' => $unitPrice,
                    'jumlah' => $qty,
                ];
            }

            $allVariantIds = array_unique(array_merge(array_keys($oldQtyByVariant), array_keys($newQtyByVariant)));
            $checkStockStmt = $pdo->prepare('SELECT jumlah_stok FROM varian_produk WHERE id_varian = ? LIMIT 1');
            foreach ($allVariantIds as $vid) {
                $delta = ($newQtyByVariant[$vid] ?? 0) - ($oldQtyByVariant[$vid] ?? 0);
                if ($delta > 0) {
                    $checkStockStmt->execute([$vid]);
                    $avail = (int)$checkStockStmt->fetchColumn();
                    if ($avail < $delta) {
                        $pdo->rollBack();
                        send_json(['success' => false, 'message' => "Stok varian #$vid tidak mencukupi untuk penambahan $delta pcs."], 409);
                    }
                }
            }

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

            $updOrder = $pdo->prepare(
                'UPDATE pesanan SET id_pelanggan = ?, ekspedisi = ?, alamat = ?, metode_bayar = ?, total_harga = ? WHERE id_pesanan = ?'
            );
            $updOrder->execute([$custId, $ekspedisi, $alamat, $metodeBayar, $totalHarga, $orderId]);

            $pdo->prepare('DELETE FROM item_pesanan WHERE id_pesanan = ?')->execute([$orderId]);
            $insItem = $pdo->prepare(
                'INSERT INTO item_pesanan (id_pesanan, id_varian, nama_produk, warna, ukuran, harga_satuan, jumlah)
                 VALUES (?, ?, ?, ?, ?, ?, ?)'
            );
            foreach ($resolvedItems as $ri) {
                $insItem->execute([$orderId, $ri['id_varian'], $ri['nama_produk'], $ri['warna'], $ri['ukuran'], $ri['harga_satuan'], $ri['jumlah']]);
            }

            $updStock = $pdo->prepare('UPDATE varian_produk SET jumlah_stok = GREATEST(0, jumlah_stok - ?) WHERE id_varian = ?');
            $insHist = $pdo->prepare(
                'INSERT INTO riwayat_stok (id_varian, id_pengguna, id_pesanan, jenis_perubahan, jumlah, keterangan)
                 VALUES (?, ?, ?, ?, ?, ?)'
            );
            foreach ($allVariantIds as $vid) {
                $delta = ($newQtyByVariant[$vid] ?? 0) - ($oldQtyByVariant[$vid] ?? 0);
                if ($delta !== 0) {
                    $updStock->execute([$delta, $vid]);
                    $absDelta = abs($delta);
                    $jenis = $delta > 0 ? 'keluar' : 'koreksi';
                    $ket = $delta > 0
                        ? "Edit pesanan $kodePesanan (+$absDelta pcs)"
                        : "Edit pesanan $kodePesanan (kembali $absDelta pcs)";
                    $insHist->execute([$vid, $idPengguna, $orderId, $jenis, $absDelta, $ket]);
                }
            }

            $pdo->commit();
            send_json(['success' => true, 'id_pesanan' => $orderId, 'kode_pesanan' => $kodePesanan, 'total_harga' => $totalHarga]);
        }

        if ($action === 'mark_shipped') {
            $kodePesanan = trim((string)($body['kode_pesanan'] ?? ''));
            $catatan = trim((string)($body['catatan'] ?? '[DIKIRIM]'));
            if ($kodePesanan === '') {
                send_json(['success' => false, 'message' => 'kode_pesanan wajib diisi.'], 400);
            }
            if (stripos($catatan, '[DIKIRIM]') === false) {
                $catatan = trim($catatan . ' [DIKIRIM]');
            }
            $upd = $pdo->prepare("UPDATE pesanan SET status_pesanan = 'terkonfirmasi', catatan = ? WHERE kode_pesanan = ?");
            $upd->execute([$catatan, $kodePesanan]);
            send_json(['success' => true, 'kode_pesanan' => $kodePesanan, 'catatan' => $catatan]);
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
