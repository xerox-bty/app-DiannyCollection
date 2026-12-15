<?php
declare(strict_types=1);
require_once __DIR__ . '/auth_middleware.php';

try {
    $user = requireAuth();

    send_json([
        'success' => true,
        'data' => [
            'id_pengguna' => (int)$user['id_pengguna'],
            'uid_firebase' => (string)$user['uid_firebase'],
            'nama' => (string)$user['nama'],
            'email' => (string)$user['email'],
            'peran' => (string)$user['peran'],
            'aktif' => (bool)$user['aktif'],
        ],
    ]);
} catch (Throwable $e) {
    send_server_error($e, 'Gagal memverifikasi sesi pengguna.');
}
