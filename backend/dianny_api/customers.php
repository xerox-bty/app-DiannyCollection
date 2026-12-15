<?php
declare(strict_types=1);
require_once __DIR__ . '/config.php';

function ensure_customer_fraud_columns(PDO $pdo): void {
    $cols = [];
    foreach ($pdo->query("SHOW COLUMNS FROM pelanggan")->fetchAll() as $row) {
        $cols[strtolower((string)$row['Field'])] = true;
    }
    if (!isset($cols['status_pelanggan'])) {
        $pdo->exec("ALTER TABLE pelanggan ADD COLUMN status_pelanggan VARCHAR(30) NOT NULL DEFAULT 'normal' AFTER nomor_wa");
    }
    if (!isset($cols['catatan_pelanggan'])) {
        $pdo->exec("ALTER TABLE pelanggan ADD COLUMN catatan_pelanggan TEXT NULL AFTER status_pelanggan");
    }
    if (!isset($cols['total_sukses'])) {
        $pdo->exec("ALTER TABLE pelanggan ADD COLUMN total_sukses INT NOT NULL DEFAULT 0 AFTER catatan_pelanggan");
    }
    if (!isset($cols['total_batal'])) {
        $pdo->exec("ALTER TABLE pelanggan ADD COLUMN total_batal INT NOT NULL DEFAULT 0 AFTER total_sukses");
    }
}

function fetch_customers_with_stats(PDO $pdo, ?string $normalizedPhone = null): array {
    $where = '';
    $params = [];
    if ($normalizedPhone !== null && $normalizedPhone !== '') {
        $where = 'WHERE pl.nomor_wa = ?';
        $params[] = $normalizedPhone;
    }

    $sql = "SELECT pl.id_pelanggan, pl.nama_pelanggan, pl.nomor_wa,
                   COALESCE(pl.status_pelanggan, 'normal') AS status_pelanggan,
                   pl.catatan_pelanggan,
                   GREATEST(COALESCE(pl.total_sukses, 0), SUM(CASE WHEN o.status_pesanan = 'terkonfirmasi' THEN 1 ELSE 0 END)) AS total_sukses,
                   GREATEST(COALESCE(pl.total_batal, 0), SUM(CASE WHEN o.status_pesanan = 'dibatalkan' THEN 1 ELSE 0 END)) AS total_batal
            FROM pelanggan pl
            LEFT JOIN pesanan o ON o.id_pelanggan = pl.id_pelanggan
            $where
            GROUP BY pl.id_pelanggan, pl.nama_pelanggan, pl.nomor_wa, pl.status_pelanggan, pl.catatan_pelanggan, pl.total_sukses, pl.total_batal
            ORDER BY CASE WHEN pl.status_pelanggan = 'terindikasi_penipu' THEN 0 ELSE 1 END, pl.nama_pelanggan ASC";

    $stmt = $pdo->prepare($sql);
    $stmt->execute($params);
    $rows = $stmt->fetchAll();
    foreach ($rows as &$r) {
        $r['id_pelanggan'] = (int)$r['id_pelanggan'];
        $r['status_pelanggan'] = (string)($r['status_pelanggan'] ?: 'normal');
        $r['catatan_pelanggan'] = $r['catatan_pelanggan'] !== null ? (string)$r['catatan_pelanggan'] : null;
        $r['total_sukses'] = (int)$r['total_sukses'];
        $r['total_batal'] = (int)$r['total_batal'];
    }
    return $rows;
}

try {
    $pdo = get_pdo();
    ensure_customer_fraud_columns($pdo);
    $method = $_SERVER['REQUEST_METHOD'];

    if ($method === 'GET') {
        $phoneQuery = isset($_GET['phone']) ? normalize_wa((string)$_GET['phone']) : null;
        $rows = fetch_customers_with_stats($pdo, $phoneQuery ?: null);
        if ($phoneQuery !== null && $phoneQuery !== '') {
            send_json([
                'success' => true,
                'customer' => count($rows) > 0 ? $rows[0] : null,
            ]);
        }
        send_json([
            'success' => true,
            'customers' => $rows,
        ]);
    }

    if ($method === 'POST') {
        $body = get_json_body();
        $action = strtolower(trim((string)($body['action'] ?? 'mark_fraud')));
        $nama = trim((string)($body['nama_pelanggan'] ?? 'Pembeli'));
        $nomorWa = normalize_wa((string)($body['nomor_wa'] ?? ''));
        $catatan = isset($body['catatan_pelanggan']) ? trim((string)$body['catatan_pelanggan']) : '';
        $actorRole = strtolower(trim((string)($body['actor_role'] ?? 'admin')));

        if (strlen($nomorWa) < 10) {
            send_json(['success' => false, 'message' => 'Nomor WhatsApp pelanggan tidak valid.'], 400);
        }

        if ($action === 'restore_normal') {
            if ($actorRole !== 'owner') {
                send_json(['success' => false, 'message' => 'Hanya Owner yang dapat memulihkan status pelanggan ke Normal.'], 403);
            }
            $stmt = $pdo->prepare(
                "UPDATE pelanggan
                 SET status_pelanggan = 'normal', catatan_pelanggan = NULL
                 WHERE nomor_wa = ?"
            );
            $stmt->execute([$nomorWa]);
            $rows = fetch_customers_with_stats($pdo, $nomorWa);
            send_json([
                'success' => true,
                'message' => 'Status pelanggan dipulihkan ke Normal.',
                'customer' => count($rows) > 0 ? $rows[0] : null,
            ]);
        }

        if ($action === 'mark_fraud') {
            $find = $pdo->prepare('SELECT id_pelanggan FROM pelanggan WHERE nomor_wa = ? LIMIT 1');
            $find->execute([$nomorWa]);
            $custId = $find->fetchColumn();
            $safeNote = $catatan !== '' ? $catatan : 'Terindikasi penipu';

            if ($custId === false) {
                $ins = $pdo->prepare(
                    "INSERT INTO pelanggan (nama_pelanggan, nomor_wa, status_pelanggan, catatan_pelanggan, total_sukses, total_batal)
                     VALUES (?, ?, 'terindikasi_penipu', ?, 0, 0)"
                );
                $ins->execute([$nama !== '' ? $nama : 'Pembeli', $nomorWa, $safeNote]);
            } else {
                $upd = $pdo->prepare(
                    "UPDATE pelanggan
                     SET status_pelanggan = 'terindikasi_penipu',
                         catatan_pelanggan = ?,
                         nama_pelanggan = CASE WHEN ? != '' THEN ? ELSE nama_pelanggan END
                     WHERE id_pelanggan = ?"
                );
                $upd->execute([$safeNote, $nama, $nama, (int)$custId]);
            }

            $rows = fetch_customers_with_stats($pdo, $nomorWa);
            send_json([
                'success' => true,
                'message' => 'Pelanggan ditandai sebagai terindikasi penipu.',
                'customer' => count($rows) > 0 ? $rows[0] : null,
            ]);
        }

        send_json(['success' => false, 'message' => 'Aksi tidak dikenal.'], 400);
    }

    send_json(['success' => false, 'message' => 'Metode tidak didukung.'], 405);
} catch (Throwable $e) {
    send_json(['success' => false, 'message' => 'Error server pelanggan: ' . $e->getMessage()], 500);
}
