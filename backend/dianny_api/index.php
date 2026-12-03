<?php
declare(strict_types=1);
require_once __DIR__ . '/config.php';

try {
    $pdo = get_pdo();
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
        'database' => DB_NAME,
        'status' => 'connected',
        'counts' => $counts,
    ]);
} catch (Throwable $e) {
    send_json([
        'success' => false,
        'message' => 'Gagal terhubung ke MySQL: ' . $e->getMessage(),
    ], 500);
}
