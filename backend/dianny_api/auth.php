<?php
declare(strict_types=1);
require_once __DIR__ . '/config.php';

try {
    $pdo = get_pdo();
    $body = get_json_body();
    $uid = trim((string)($body['uid_firebase'] ?? $_GET['uid_firebase'] ?? ''));
    $email = trim((string)($body['email'] ?? $_GET['email'] ?? ''));

    if ($uid === '' && $email === '') {
        send_json(['success' => false, 'message' => 'uid_firebase atau email wajib dikirim.'], 400);
    }

    $user = null;
    if ($uid !== '') {
        $stmt = $pdo->prepare('SELECT id_pengguna, uid_firebase, nama, email, peran, aktif FROM pengguna WHERE uid_firebase = ? LIMIT 1');
        $stmt->execute([$uid]);
        $user = $stmt->fetch() ?: null;
    }

    if ($user === null && $email !== '') {
        $stmt = $pdo->prepare('SELECT id_pengguna, uid_firebase, nama, email, peran, aktif FROM pengguna WHERE LOWER(email) = LOWER(?) LIMIT 1');
        $stmt->execute([$email]);
        $user = $stmt->fetch() ?: null;

        if ($user !== null && $uid !== '' && $user['uid_firebase'] !== $uid) {
            $upd = $pdo->prepare('UPDATE pengguna SET uid_firebase = ? WHERE id_pengguna = ?');
            $upd->execute([$uid, $user['id_pengguna']]);
            $user['uid_firebase'] = $uid;
        }
    }

    if ($user === null) {
        send_json(['success' => false, 'message' => 'Akun Firebase belum terdaftar di tabel pengguna Dianny Collection.'], 404);
    }

    if ((int)$user['aktif'] !== 1) {
        send_json(['success' => false, 'message' => 'Akun pengguna sedang dinonaktifkan.'], 403);
    }

    send_json([
        'success' => true,
        'data' => [
            'id_pengguna' => (int)$user['id_pengguna'],
            'uid_firebase' => (string)$user['uid_firebase'],
            'nama' => (string)$user['nama'],
            'email' => (string)$user['email'],
            'peran' => (string)$user['peran'],
            'aktif' => (int)$user['aktif'] === 1,
        ],
    ]);
} catch (Throwable $e) {
    send_json(['success' => false, 'message' => $e->getMessage()], 500);
}
