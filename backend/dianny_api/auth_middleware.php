<?php
declare(strict_types=1);

require_once __DIR__ . '/config.php';

const FIREBASE_X509_CERTS_URL = 'https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com';
const FIREBASE_JWT_LEEWAY_SEC = 60;

function get_authorization_header(): ?string {
    $candidates = [
        $_SERVER['HTTP_AUTHORIZATION'] ?? null,
        $_SERVER['REDIRECT_HTTP_AUTHORIZATION'] ?? null,
        $_SERVER['Authorization'] ?? null,
    ];
    foreach ($candidates as $val) {
        if (is_string($val) && trim($val) !== '') {
            return trim($val);
        }
    }

    if (function_exists('apache_request_headers')) {
        $headers = apache_request_headers();
        if (is_array($headers)) {
            foreach ($headers as $name => $value) {
                if (strcasecmp((string)$name, 'Authorization') === 0 && is_string($value) && trim($value) !== '') {
                    return trim($value);
                }
            }
        }
    }

    if (function_exists('getallheaders')) {
        $headers = getallheaders();
        if (is_array($headers)) {
            foreach ($headers as $name => $value) {
                if (strcasecmp((string)$name, 'Authorization') === 0 && is_string($value) && trim($value) !== '') {
                    return trim($value);
                }
            }
        }
    }

    return null;
}

function extract_bearer_token(): ?string {
    $header = get_authorization_header();
    if ($header === null) {
        return null;
    }
    if (!preg_match('/^Bearer\s+([A-Za-z0-9\-_]+\.[A-Za-z0-9\-_]+\.[A-Za-z0-9\-_]+)$/i', $header, $matches)) {
        return null;
    }
    return $matches[1];
}

function base64url_decode_strict(string $data): ?string {
    if ($data === '' || !preg_match('/^[A-Za-z0-9\-_]+$/', $data)) {
        return null;
    }
    $remainder = strlen($data) % 4;
    if ($remainder === 1) {
        return null;
    }
    if ($remainder > 0) {
        $data .= str_repeat('=', 4 - $remainder);
    }
    $decoded = base64_decode(strtr($data, '-_', '+/'), true);
    return $decoded === false ? null : $decoded;
}

function get_firebase_certs_cache_path(): string {
    return rtrim(sys_get_temp_dir(), '/\\') . DIRECTORY_SEPARATOR . 'dicora_firebase_x509_certs.json';
}

function fetch_google_x509_certs(bool $forceRefresh = false): array {
    $cachePath = get_firebase_certs_cache_path();

    if (!$forceRefresh && is_file($cachePath)) {
        $rawCache = @file_get_contents($cachePath);
        if (is_string($rawCache) && $rawCache !== '') {
            $cached = json_decode($rawCache, true);
            if (
                is_array($cached) &&
                isset($cached['expires_at'], $cached['certs']) &&
                is_int($cached['expires_at']) &&
                time() < $cached['expires_at'] &&
                is_array($cached['certs']) &&
                count($cached['certs']) > 0
            ) {
                return $cached['certs'];
            }
        }
    }

    $body = null;
    $maxAge = 3600;

    if (function_exists('curl_init')) {
        $ch = curl_init(FIREBASE_X509_CERTS_URL);
        if ($ch !== false) {
            curl_setopt_array($ch, [
                CURLOPT_RETURNTRANSFER => true,
                CURLOPT_HEADER => true,
                CURLOPT_CONNECTTIMEOUT => 5,
                CURLOPT_TIMEOUT => 8,
                CURLOPT_SSL_VERIFYPEER => true,
                CURLOPT_SSL_VERIFYHOST => 2,
                CURLOPT_USERAGENT => 'DICORA-API/1.0',
            ]);
            $response = curl_exec($ch);
            $httpCode = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
            $headerSize = (int)curl_getinfo($ch, CURLINFO_HEADER_SIZE);
            curl_close($ch);

            if (is_string($response) && $httpCode === 200) {
                $rawHeaders = substr($response, 0, $headerSize);
                $body = substr($response, $headerSize);
                if (preg_match('/cache-control:[^\r\n]*max-age=(\d+)/i', $rawHeaders, $m)) {
                    $maxAge = max(300, min(21600, (int)$m[1]));
                }
            }
        }
    }

    if ($body === null) {
        $ctx = stream_context_create([
            'http' => [
                'method' => 'GET',
                'timeout' => 8,
                'header' => "User-Agent: DICORA-API/1.0\r\n",
            ],
            'ssl' => [
                'verify_peer' => true,
                'verify_peer_name' => true,
            ],
        ]);
        $fetched = @file_get_contents(FIREBASE_X509_CERTS_URL, false, $ctx);
        if (is_string($fetched) && $fetched !== '') {
            $body = $fetched;
        }
    }

    if (is_string($body) && $body !== '') {
        $certs = json_decode($body, true);
        if (is_array($certs) && count($certs) > 0) {
            $cachePayload = json_encode([
                'expires_at' => time() + $maxAge,
                'certs' => $certs,
            ], JSON_UNESCAPED_SLASHES);
            if (is_string($cachePayload)) {
                @file_put_contents($cachePath, $cachePayload, LOCK_EX);
            }
            return $certs;
        }
    }

    // Fallback ke cache lama jika Google metadata sementara tidak terjangkau
    if (is_file($cachePath)) {
        $rawCache = @file_get_contents($cachePath);
        $cached = is_string($rawCache) ? json_decode($rawCache, true) : null;
        if (is_array($cached) && is_array($cached['certs'] ?? null) && count($cached['certs']) > 0) {
            return $cached['certs'];
        }
    }

    return [];
}

function verify_firebase_id_token(string $jwt): ?array {
    $parts = explode('.', $jwt);
    if (count($parts) !== 3) {
        return null;
    }

    [$headerB64, $payloadB64, $signatureB64] = $parts;
    $headerRaw = base64url_decode_strict($headerB64);
    $payloadRaw = base64url_decode_strict($payloadB64);
    $signatureRaw = base64url_decode_strict($signatureB64);

    if ($headerRaw === null || $payloadRaw === null || $signatureRaw === null) {
        return null;
    }

    $header = json_decode($headerRaw, true);
    $payload = json_decode($payloadRaw, true);
    if (!is_array($header) || !is_array($payload)) {
        return null;
    }

    if (($header['alg'] ?? '') !== 'RS256') {
        return null;
    }
    $kid = isset($header['kid']) && is_string($header['kid']) ? trim($header['kid']) : '';
    if ($kid === '') {
        return null;
    }

    $certs = fetch_google_x509_certs(false);
    if (!isset($certs[$kid])) {
        $certs = fetch_google_x509_certs(true);
    }
    if (!isset($certs[$kid]) || !is_string($certs[$kid])) {
        return null;
    }

    $pubKey = openssl_pkey_get_public($certs[$kid]);
    if ($pubKey === false) {
        return null;
    }

    $signedData = $headerB64 . '.' . $payloadB64;
    $verified = openssl_verify($signedData, $signatureRaw, $pubKey, OPENSSL_ALGO_SHA256);
    if ($verified !== 1) {
        return null;
    }

    $now = time();
    $expectedAud = FIREBASE_PROJECT_ID;
    $expectedIss = 'https://securetoken.google.com/' . FIREBASE_PROJECT_ID;

    $aud = $payload['aud'] ?? null;
    $iss = $payload['iss'] ?? null;
    $exp = $payload['exp'] ?? null;
    $iat = $payload['iat'] ?? null;
    $sub = $payload['sub'] ?? null;
    $authTime = $payload['auth_time'] ?? null;

    if (!is_string($aud) || $aud !== $expectedAud) {
        return null;
    }
    if (!is_string($iss) || $iss !== $expectedIss) {
        return null;
    }
    if (!is_int($exp) && !is_numeric($exp)) {
        return null;
    }
    if ((int)$exp <= ($now - FIREBASE_JWT_LEEWAY_SEC)) {
        return null;
    }
    if (!is_int($iat) && !is_numeric($iat)) {
        return null;
    }
    if ((int)$iat > ($now + FIREBASE_JWT_LEEWAY_SEC)) {
        return null;
    }
    if ($authTime !== null && (int)$authTime > ($now + FIREBASE_JWT_LEEWAY_SEC)) {
        return null;
    }
    if (!is_string($sub) || trim($sub) === '' || strlen($sub) > 128) {
        return null;
    }

    return $payload;
}

function resolve_authenticated_user(bool $strict): ?array {
    static $cachedUser = null;
    if ($cachedUser !== null) {
        return $cachedUser;
    }

    $token = extract_bearer_token();
    if ($token === null) {
        if ($strict) {
            send_json([
                'success' => false,
                'message' => 'Akses ditolak. Token autentikasi tidak ditemukan atau format Authorization tidak valid.',
            ], 401);
        }
        return null;
    }

    $claims = verify_firebase_id_token($token);
    if ($claims === null) {
        if ($strict) {
            send_json([
                'success' => false,
                'message' => 'Token autentikasi tidak valid atau sudah kedaluwarsa.',
            ], 401);
        }
        return null;
    }

    $uid = trim((string)$claims['sub']);
    $email = isset($claims['email']) && is_string($claims['email']) ? strtolower(trim($claims['email'])) : '';
    $emailVerified = !empty($claims['email_verified']) || ($email !== '' && str_ends_with($email, '@diannycollection.id'));

    $pdo = get_pdo();

    $stmt = $pdo->prepare('SELECT id_pengguna, uid_firebase, nama, email, peran, aktif FROM pengguna WHERE uid_firebase = ? LIMIT 1');
    $stmt->execute([$uid]);
    $user = $stmt->fetch() ?: null;

    if ($user === null && $email !== '' && $emailVerified) {
        $stmtEmail = $pdo->prepare('SELECT id_pengguna, uid_firebase, nama, email, peran, aktif FROM pengguna WHERE LOWER(email) = LOWER(?) LIMIT 1');
        $stmtEmail->execute([$email]);
        $user = $stmtEmail->fetch() ?: null;

        if ($user !== null && (string)$user['uid_firebase'] !== $uid) {
            $upd = $pdo->prepare('UPDATE pengguna SET uid_firebase = ? WHERE id_pengguna = ?');
            $upd->execute([$uid, (int)$user['id_pengguna']]);
            $user['uid_firebase'] = $uid;
        }
    }

    if ($user === null) {
        if ($strict) {
            send_json([
                'success' => false,
                'message' => 'Akun belum terdaftar di sistem Dianny Collection.',
            ], 403);
        }
        return null;
    }

    if ((int)$user['aktif'] !== 1) {
        if ($strict) {
            send_json([
                'success' => false,
                'message' => 'Akun Anda sedang dinonaktifkan oleh Owner.',
            ], 403);
        }
        return null;
    }

    $cachedUser = [
        'id_pengguna' => (int)$user['id_pengguna'],
        'uid_firebase' => (string)$user['uid_firebase'],
        'nama' => (string)$user['nama'],
        'email' => (string)$user['email'],
        'peran' => strtolower(trim((string)$user['peran'])),
        'aktif' => true,
        'claims' => $claims,
    ];
    return $cachedUser;
}

function requireAuth(): array {
    $user = resolve_authenticated_user(true);
    return $user ?? [];
}

function requireRole(array $allowedRoles): array {
    $user = requireAuth();
    $normalized = array_map(
        static fn($role): string => strtolower(trim((string)$role)),
        $allowedRoles
    );
    if (!in_array($user['peran'], $normalized, true)) {
        send_json([
            'success' => false,
            'message' => 'Akses ditolak. Anda tidak memiliki izin untuk mengakses fitur ini.',
        ], 403);
    }
    return $user;
}

function tryOptionalAuth(): ?array {
    return resolve_authenticated_user(false);
}
