<?php
declare(strict_types=1);
require_once __DIR__ . '/config.php';

if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
    send_json(['success' => false, 'message' => 'Metode harus POST.'], 405);
}

$uploadsDir = __DIR__ . '/uploads';
if (!is_dir($uploadsDir) && !mkdir($uploadsDir, 0775, true) && !is_dir($uploadsDir)) {
    send_json(['success' => false, 'message' => 'Gagal membuat folder uploads di server.'], 500);
}

$allowedMimeToExt = [
    'image/jpeg' => 'jpg',
    'image/jpg'  => 'jpg',
    'image/png'  => 'png',
    'image/webp' => 'webp',
];
$maxBytes = 8 * 1024 * 1024; // 8 MB

$sanitizeSlug = static function (string $raw): string {
    $slug = strtolower(trim($raw));
    $slug = preg_replace('/[^a-z0-9]+/', '_', $slug) ?? '';
    $slug = trim($slug, '_');
    return $slug !== '' ? substr($slug, 0, 36) : 'produk';
};

try {
    // Mode 1: Multipart upload ($_FILES['photo'] atau $_FILES['file'])
    $fileField = $_FILES['photo'] ?? $_FILES['file'] ?? null;
    if (is_array($fileField)) {
        if (($fileField['error'] ?? UPLOAD_ERR_NO_FILE) !== UPLOAD_ERR_OK) {
            send_json(['success' => false, 'message' => 'Upload file gagal (kode error: ' . (int)$fileField['error'] . ').'], 400);
        }

        $tmpPath = (string)($fileField['tmp_name'] ?? '');
        $size = (int)($fileField['size'] ?? 0);
        if ($tmpPath === '' || !is_uploaded_file($tmpPath)) {
            send_json(['success' => false, 'message' => 'File upload tidak valid.'], 400);
        }
        if ($size <= 0 || $size > $maxBytes) {
            send_json(['success' => false, 'message' => 'Ukuran foto maksimal 8 MB.'], 400);
        }

        $finfo = new finfo(FILEINFO_MIME_TYPE);
        $detectedMime = strtolower((string)$finfo->file($tmpPath));
        $ext = $allowedMimeToExt[$detectedMime] ?? null;
        if ($ext === null) {
            // Fallback ke ekstensi nama file jika finfo mengembalikan octet-stream
            $origExt = strtolower(pathinfo((string)($fileField['name'] ?? ''), PATHINFO_EXTENSION));
            if (in_array($origExt, ['jpg', 'jpeg', 'png', 'webp'], true)) {
                $ext = $origExt === 'jpeg' ? 'jpg' : $origExt;
            } else {
                send_json(['success' => false, 'message' => 'Format foto harus JPG, PNG, atau WEBP.'], 400);
            }
        }

        $skuHint = $sanitizeSlug((string)($_POST['sku'] ?? pathinfo((string)($fileField['name'] ?? ''), PATHINFO_FILENAME)));
        $rand = bin2hex(random_bytes(3));
        $filename = $skuHint . '_' . time() . '_' . $rand . '.' . $ext;
        $targetPath = $uploadsDir . '/' . $filename;

        if (!move_uploaded_file($tmpPath, $targetPath)) {
            send_json(['success' => false, 'message' => 'Gagal menyimpan file foto ke folder uploads.'], 500);
        }

        send_json([
            'success'   => true,
            'path_foto' => 'uploads/' . $filename,
            'filename'  => $filename,
        ]);
    }

    // Mode 2: JSON body dengan photo_base64 (opsional fallback)
    $body = get_json_body();
    $base64Raw = trim((string)($body['photo_base64'] ?? ''));
    if ($base64Raw === '') {
        send_json(['success' => false, 'message' => 'File foto tidak ditemukan pada permintaan.'], 400);
    }

    $ext = 'jpg';
    if (preg_match('/^data:image\/(jpeg|jpg|png|webp);base64,/i', $base64Raw, $m)) {
        $matched = strtolower($m[1]);
        $ext = $matched === 'jpeg' ? 'jpg' : $matched;
        $base64Raw = substr($base64Raw, strlen($m[0]));
    }

    $decoded = base64_decode($base64Raw, true);
    if ($decoded === false || strlen($decoded) === 0) {
        send_json(['success' => false, 'message' => 'Data base64 foto tidak valid.'], 400);
    }
    if (strlen($decoded) > $maxBytes) {
        send_json(['success' => false, 'message' => 'Ukuran foto maksimal 8 MB.'], 400);
    }

    $skuHint = $sanitizeSlug((string)($body['sku'] ?? $body['filename'] ?? 'produk'));
    $rand = bin2hex(random_bytes(3));
    $filename = $skuHint . '_' . time() . '_' . $rand . '.' . $ext;
    $targetPath = $uploadsDir . '/' . $filename;

    if (file_put_contents($targetPath, $decoded) === false) {
        send_json(['success' => false, 'message' => 'Gagal menulis file foto ke folder uploads.'], 500);
    }

    send_json([
        'success'   => true,
        'path_foto' => 'uploads/' . $filename,
        'filename'  => $filename,
    ]);
} catch (Throwable $e) {
    send_json(['success' => false, 'message' => 'Error server saat unggah foto: ' . $e->getMessage()], 500);
}
