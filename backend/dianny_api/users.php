<?php
declare(strict_types=1);
require_once __DIR__ . '/auth_middleware.php';

function ensure_hp_column(PDO $pdo): void {
    $col = $pdo->query("SHOW COLUMNS FROM pengguna LIKE 'hp'")->fetch();
    if (!$col) {
        $pdo->exec("ALTER TABLE pengguna ADD COLUMN hp VARCHAR(25) NULL AFTER email");
    }
}

try {
    requireRole(['owner']);
    $pdo = get_pdo();
    ensure_hp_column($pdo);
    $method = $_SERVER['REQUEST_METHOD'];

    if ($method === 'GET') {
        $rows = $pdo->query(
            "SELECT id_pengguna, uid_firebase, nama, email, COALESCE(hp, '') AS hp, peran, aktif
             FROM pengguna
             ORDER BY peran DESC, aktif DESC, nama ASC"
        )->fetchAll();
        foreach ($rows as &$r) {
            $r['id_pengguna'] = (int)$r['id_pengguna'];
            $r['aktif'] = (int)$r['aktif'] === 1;
        }
        send_json(['success' => true, 'users' => $rows]);
    }

    if ($method === 'POST') {
        $body = get_json_body();
        $action = trim((string)($body['action'] ?? 'create'));
        $uid = trim((string)($body['uid_firebase'] ?? ''));
        $nama = trim((string)($body['nama'] ?? ''));
        $email = strtolower(trim((string)($body['email'] ?? '')));
        $hp = trim((string)($body['hp'] ?? ''));
        $role = strtolower(trim((string)($body['role'] ?? $body['peran'] ?? 'admin')));
        if ($role !== 'owner') {
            $role = 'admin';
        }
        $aktifFlag = array_key_exists('is_active', $body) ? $body['is_active'] : ($body['aktif'] ?? 1);
        $aktif = !empty($aktifFlag) ? 1 : 0;

        if ($uid === '') {
            send_json(['success' => false, 'message' => 'Firebase UID asli wajib dikirim.'], 400);
        }
        if (stripos($uid, 'local_admin_') === 0) {
            send_json(['success' => false, 'message' => 'ID lokal (local_admin_*) ditolak. Gunakan Firebase UID asli.'], 400);
        }

        if ($action === 'create') {
            if ($nama === '' || $email === '') {
                send_json(['success' => false, 'message' => 'Nama dan email wajib diisi.'], 400);
            }
            $stmt = $pdo->prepare(
                "INSERT INTO pengguna (uid_firebase, nama, email, hp, peran, aktif)
                 VALUES (?, ?, ?, ?, ?, ?)
                 ON DUPLICATE KEY UPDATE
                    uid_firebase = VALUES(uid_firebase),
                    nama = VALUES(nama),
                    hp = VALUES(hp),
                    aktif = VALUES(aktif)"
            );
            $stmt->execute([$uid, $nama, $email, $hp !== '' ? $hp : null, $role, $aktif]);
            send_json([
                'success' => true,
                'uid_firebase' => $uid,
                'email' => $email,
                'hp' => $hp,
                'role' => $role,
                'is_active' => $aktif,
            ]);
        }

        if ($action === 'update') {
            $stmt = $pdo->prepare(
                "UPDATE pengguna SET nama = ?, email = ?, hp = ? WHERE uid_firebase = ? OR LOWER(email) = LOWER(?)"
            );
            $stmt->execute([$nama, $email, $hp !== '' ? $hp : null, $uid, $email]);
            send_json(['success' => true, 'uid_firebase' => $uid, 'email' => $email, 'hp' => $hp]);
        }

        if ($action === 'toggle_active') {
            $stmt = $pdo->prepare(
                "UPDATE pengguna SET aktif = ? WHERE uid_firebase = ? OR LOWER(email) = LOWER(?)"
            );
            $stmt->execute([$aktif, $uid, $email]);
            send_json(['success' => true, 'uid_firebase' => $uid, 'is_active' => $aktif]);
        }

        if ($action === 'delete') {
            $sel = $pdo->prepare("SELECT id_pengguna FROM pengguna WHERE uid_firebase = ? LIMIT 1");
            $sel->execute([$uid]);
            $rowId = $sel->fetchColumn();
            if ($rowId === false) {
                send_json(['success' => true, 'message' => 'Pengguna tidak ditemukan.']);
            }
            $chk = $pdo->prepare("SELECT COUNT(*) FROM pesanan WHERE id_pengguna = ?");
            $chk->execute([(int)$rowId]);
            if ((int)$chk->fetchColumn() > 0) {
                $pdo->prepare("UPDATE pengguna SET aktif = 0 WHERE id_pengguna = ?")->execute([(int)$rowId]);
                send_json(['success' => true, 'deleted' => false, 'is_active' => 0]);
            } else {
                $pdo->prepare("DELETE FROM pengguna WHERE id_pengguna = ?")->execute([(int)$rowId]);
                send_json(['success' => true, 'deleted' => true]);
            }
        }

        send_json(['success' => false, 'message' => 'Action tidak dikenal.'], 400);
    }

    send_json(['success' => false, 'message' => 'Method tidak didukung.'], 405);
} catch (Throwable $e) {
    send_server_error($e, 'Gagal memproses data pengguna.');
}
