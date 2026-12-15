<?php
declare(strict_types=1);
require_once __DIR__ . '/auth_middleware.php';

try {
    $pdo = get_pdo();
    $authUser = tryOptionalAuth();

    if ($authUser === null) {
        $pdo->query('SELECT 1')->fetchColumn();
        send_json([
            'success' => true,
            'app' => 'Dianny Collection REST API',
            'status' => 'connected',
        ]);
    }

    $counts = [
        'kategori' => (int)$pdo->query('SELECT COUNT(*) FROM kategori')->fetchColumn(),
        'pengguna' => (int)$pdo->query('SELECT COUNT(*) FROM pengguna')->fetchColumn(),
        'produk' => (int)$pdo->query('SELECT COUNT(*) FROM produk WHERE aktif = 1')->fetchColumn(),
        'varian_produk' => (int)$pdo->query('SELECT COUNT(*) FROM varian_produk WHERE aktif = 1')->fetchColumn(),
        'pelanggan' => (int)$pdo->query('SELECT COUNT(*) FROM pelanggan')->fetchColumn(),
        'pesanan' => (int)$pdo->query('SELECT COUNT(*) FROM pesanan')->fetchColumn(),
    ];
    send_json([
        'success' => true,
        'app' => 'Dianny Collection REST API',
        'status' => 'connected',
        'counts' => $counts,
    ]);
} catch (Throwable $e) {
    send_server_error($e, 'Gagal terhubung ke layanan server.');
}
