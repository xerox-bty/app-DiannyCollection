<?php
declare(strict_types=1);
require_once __DIR__ . '/auth_middleware.php';

try {
    $authUser = requireAuth();
    $pdo = get_pdo();
    $method = $_SERVER['REQUEST_METHOD'];

    if ($method === 'GET') {
        $categories = $pdo->query('SELECT id_kategori, nama_kategori FROM kategori ORDER BY id_kategori ASC')->fetchAll();

        $sql = 'SELECT p.id_produk, p.kode_produk, p.nama_produk, p.id_kategori, k.nama_kategori,
                       p.harga, p.path_foto, p.batas_stok_menipis, p.aktif
                FROM produk p
                INNER JOIN kategori k ON k.id_kategori = p.id_kategori
                WHERE p.aktif = 1
                ORDER BY p.id_produk DESC';
        $products = $pdo->query($sql)->fetchAll();

        $varStmt = $pdo->prepare('SELECT id_varian, id_produk, warna, ukuran, jumlah_stok, aktif FROM varian_produk WHERE id_produk = ? AND aktif = 1 ORDER BY id_varian ASC');
        foreach ($products as &$p) {
            $p['id_produk'] = (int)$p['id_produk'];
            $p['id_kategori'] = (int)$p['id_kategori'];
            $p['harga'] = (int)$p['harga'];
            $p['batas_stok_menipis'] = (int)$p['batas_stok_menipis'];
            $p['aktif'] = (int)$p['aktif'] === 1;

            $varStmt->execute([$p['id_produk']]);
            $vars = $varStmt->fetchAll();
            foreach ($vars as &$v) {
                $v['id_varian'] = (int)$v['id_varian'];
                $v['id_produk'] = (int)$v['id_produk'];
                $v['jumlah_stok'] = (int)$v['jumlah_stok'];
                $v['aktif'] = (int)$v['aktif'] === 1;
            }
            $p['varians'] = $vars;
        }

        send_json([
            'success' => true,
            'categories' => $categories,
            'products' => $products,
        ]);
    }

    if ($method === 'POST') {
        $body = get_json_body();
        $idProduk = isset($body['id_produk']) ? (int)$body['id_produk'] : 0;
        $kodeProduk = strtoupper(trim((string)($body['kode_produk'] ?? '')));
        $namaProduk = trim((string)($body['nama_produk'] ?? ''));
        $namaKategori = trim((string)($body['nama_kategori'] ?? 'Kebaya'));
        $harga = (int)($body['harga'] ?? 0);
        $pathFoto = isset($body['path_foto']) && trim((string)$body['path_foto']) !== '' ? trim((string)$body['path_foto']) : null;
        if ($pathFoto !== null && !preg_match('#^(https?://|content://|file://|drawable:)#i', $pathFoto)) {
            $pathFoto = ltrim(str_replace('\\', '/', $pathFoto), '/');
        }
        if ($pathFoto === null && !empty($body['photo_base64'])) {
            $rawB64 = trim((string)$body['photo_base64']);
            $ext = 'jpg';
            if (preg_match('/^data:image\/(jpeg|jpg|png|webp);base64,/i', $rawB64, $m)) {
                $ext = strtolower($m[1]) === 'jpeg' ? 'jpg' : strtolower($m[1]);
                $rawB64 = substr($rawB64, strlen($m[0]));
            }
            $bytes = base64_decode($rawB64, true);
            if ($bytes !== false && strlen($bytes) > 0 && strlen($bytes) <= 8 * 1024 * 1024) {
                $uploadsDir = __DIR__ . '/uploads';
                if (!is_dir($uploadsDir)) {
                    @mkdir($uploadsDir, 0775, true);
                }
                $slug = trim(preg_replace('/[^a-z0-9]+/', '_', strtolower($kodeProduk ?: $namaProduk)) ?? '', '_');
                $fname = ($slug !== '' ? substr($slug, 0, 32) : 'produk') . '_' . time() . '_' . bin2hex(random_bytes(3)) . '.' . $ext;
                if (@file_put_contents($uploadsDir . '/' . $fname, $bytes) !== false) {
                    $pathFoto = 'uploads/' . $fname;
                }
            }
        }
        $batasMenipis = max(0, (int)($body['batas_stok_menipis'] ?? 3));
        $warna = trim((string)($body['warna'] ?? 'Marun'));
        $sizes = is_array($body['sizes'] ?? null) ? $body['sizes'] : ['M'];
        $stokAwal = max(0, (int)($body['stok_awal'] ?? 0));
        $idPengguna = (int)$authUser['id_pengguna'];

        if ($namaProduk === '' || $kodeProduk === '') {
            send_json(['success' => false, 'message' => 'kode_produk dan nama_produk wajib diisi.'], 400);
        }

        $pdo->beginTransaction();

        $catStmt = $pdo->prepare('SELECT id_kategori FROM kategori WHERE LOWER(nama_kategori) = LOWER(?) LIMIT 1');
        $catStmt->execute([$namaKategori]);
        $catId = $catStmt->fetchColumn();
        if ($catId === false) {
            $insCat = $pdo->prepare('INSERT INTO kategori (nama_kategori) VALUES (?)');
            $insCat->execute([$namaKategori]);
            $catId = (int)$pdo->lastInsertId();
        } else {
            $catId = (int)$catId;
        }

        if ($idProduk <= 0) {
            $checkSku = $pdo->prepare('SELECT id_produk FROM produk WHERE kode_produk = ? LIMIT 1');
            $checkSku->execute([$kodeProduk]);
            $existingId = $checkSku->fetchColumn();
            if ($existingId !== false) {
                $idProduk = (int)$existingId;
            }
        }

        if ($idProduk <= 0) {
            $ins = $pdo->prepare(
                'INSERT INTO produk (kode_produk, nama_produk, id_kategori, harga, path_foto, batas_stok_menipis, aktif)
                 VALUES (?, ?, ?, ?, ?, ?, 1)'
            );
            $ins->execute([$kodeProduk, $namaProduk, $catId, $harga, $pathFoto, $batasMenipis]);
            $idProduk = (int)$pdo->lastInsertId();
        } else {
            $upd = $pdo->prepare(
                'UPDATE produk SET kode_produk = ?, nama_produk = ?, id_kategori = ?, harga = ?, path_foto = COALESCE(?, path_foto), batas_stok_menipis = ?
                 WHERE id_produk = ?'
            );
            $upd->execute([$kodeProduk, $namaProduk, $catId, $harga, $pathFoto, $batasMenipis, $idProduk]);
        }

        $findVar = $pdo->prepare('SELECT id_varian, jumlah_stok FROM varian_produk WHERE id_produk = ? AND LOWER(warna) = LOWER(?) AND LOWER(ukuran) = LOWER(?) LIMIT 1');
        $insVar = $pdo->prepare('INSERT INTO varian_produk (id_produk, warna, ukuran, jumlah_stok, aktif) VALUES (?, ?, ?, ?, 1)');
        $updVar = $pdo->prepare('UPDATE varian_produk SET jumlah_stok = ?, aktif = 1 WHERE id_varian = ?');
        $insHist = $pdo->prepare('INSERT INTO riwayat_stok (id_varian, id_pengguna, id_pesanan, jenis_perubahan, jumlah, keterangan) VALUES (?, ?, NULL, ?, ?, ?)');

        $variantsInput = [];
        if (is_array($body['variants'] ?? null) && count($body['variants']) > 0) {
            foreach ($body['variants'] as $rawVar) {
                if (!is_array($rawVar)) continue;
                $vColor = trim((string)($rawVar['warna'] ?? ''));
                $vSize = trim((string)($rawVar['ukuran'] ?? ''));
                $vStock = max(0, (int)($rawVar['jumlah_stok'] ?? 0));
                if ($vColor === '' || $vSize === '') continue;
                $variantsInput[] = ['warna' => $vColor, 'ukuran' => $vSize, 'jumlah_stok' => $vStock];
            }
        } else {
            foreach ($sizes as $rawSize) {
                $size = trim((string)$rawSize);
                if ($size === '') continue;
                $variantsInput[] = ['warna' => $warna, 'ukuran' => $size, 'jumlah_stok' => $stokAwal];
            }
        }

        $keptVariantIds = [];
        foreach ($variantsInput as $itemVar) {
            $vColor = $itemVar['warna'];
            $vSize = $itemVar['ukuran'];
            $vStock = $itemVar['jumlah_stok'];

            $findVar->execute([$idProduk, $vColor, $vSize]);
            $existingVar = $findVar->fetch();
            if ($existingVar === false) {
                $insVar->execute([$idProduk, $vColor, $vSize, $vStock]);
                $newVarId = (int)$pdo->lastInsertId();
                $keptVariantIds[] = $newVarId;
                if ($vStock > 0) {
                    $insHist->execute([$newVarId, $idPengguna, 'masuk', $vStock, "Stok awal $kodeProduk ($vColor/$vSize)"]);
                }
            } else {
                $varId = (int)$existingVar['id_varian'];
                $oldStock = (int)$existingVar['jumlah_stok'];
                $updVar->execute([$vStock, $varId]);
                $keptVariantIds[] = $varId;
                $delta = $vStock - $oldStock;
                if ($delta !== 0) {
                    $insHist->execute([$varId, $idPengguna, 'koreksi', abs($delta), "Penyesuaian stok $vColor/$vSize: $oldStock -> $vStock"]);
                }
            }
        }

        if (is_array($body['variants'] ?? null) && count($keptVariantIds) > 0) {
            $placeholders = implode(',', array_fill(0, count($keptVariantIds), '?'));
            $deactivate = $pdo->prepare("UPDATE varian_produk SET aktif = 0 WHERE id_produk = ? AND id_varian NOT IN ($placeholders)");
            $deactivate->execute(array_merge([$idProduk], $keptVariantIds));
        }

        $pdo->commit();
        send_json(['success' => true, 'id_produk' => $idProduk, 'kode_produk' => $kodeProduk]);
    }

    send_json(['success' => false, 'message' => 'Method tidak didukung.'], 405);
} catch (Throwable $e) {
    if (isset($pdo) && $pdo->inTransaction()) {
        $pdo->rollBack();
    }
    send_server_error($e, 'Gagal memproses data produk.');
}
