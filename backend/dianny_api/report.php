<?php
declare(strict_types=1);
require_once __DIR__ . '/auth_middleware.php';

try {
    requireRole(['owner']);
    $pdo = get_pdo();

    $summarySql = "SELECT
        COALESCE(SUM(CASE WHEN status_pesanan = 'terkonfirmasi' THEN total_harga ELSE 0 END), 0) AS revenue,
        COALESCE(SUM(CASE WHEN status_pesanan = 'terkonfirmasi' THEN 1 ELSE 0 END), 0) AS completed_orders,
        COALESCE(SUM(CASE WHEN status_pesanan = 'dibatalkan' THEN 1 ELSE 0 END), 0) AS cancelled_orders
        FROM pesanan
        WHERE waktu_dibuat >= DATE_SUB(NOW(), INTERVAL ? DAY)";

    $stmtWeek = $pdo->prepare($summarySql);
    $stmtWeek->execute([7]);
    $week = $stmtWeek->fetch();

    $stmtMonth = $pdo->prepare($summarySql);
    $stmtMonth->execute([30]);
    $month = $stmtMonth->fetch();

    $topSql = "SELECT i.nama_produk,
                      SUM(i.jumlah) AS total_terjual,
                      SUM(i.jumlah * i.harga_satuan) AS total_omzet
               FROM item_pesanan i
               INNER JOIN pesanan o ON o.id_pesanan = i.id_pesanan
               WHERE o.status_pesanan NOT IN ('draft', 'dibatalkan')
                 AND o.waktu_dibuat >= DATE_SUB(NOW(), INTERVAL ? DAY)
               GROUP BY i.nama_produk
               ORDER BY total_terjual DESC, total_omzet DESC
               LIMIT 5";

    $stmtTopWeek = $pdo->prepare($topSql);
    $stmtTopWeek->execute([7]);
    $topWeek = $stmtTopWeek->fetchAll();

    $stmtTopMonth = $pdo->prepare($topSql);
    $stmtTopMonth->execute([30]);
    $topMonth = $stmtTopMonth->fetchAll();

    send_json([
        'success' => true,
        'week' => [
            'revenue' => (int)$week['revenue'],
            'completed_orders' => (int)$week['completed_orders'],
            'cancelled_orders' => (int)$week['cancelled_orders'],
            'top_products' => $topWeek,
        ],
        'month' => [
            'revenue' => (int)$month['revenue'],
            'completed_orders' => (int)$month['completed_orders'],
            'cancelled_orders' => (int)$month['cancelled_orders'],
            'top_products' => $topMonth,
        ],
    ]);
} catch (Throwable $e) {
    send_server_error($e, 'Gagal memuat laporan penjualan.');
}
