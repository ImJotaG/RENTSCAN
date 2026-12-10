<?php
// Sirve los videos de los botones del launcher.
require __DIR__ . '/lib.php';
$v = basename((string)($_GET['v'] ?? ''));
$file = VIDEOS_DIR . '/' . $v;
if ($v === '' || !preg_match('/\.(mp4|webm)$/', $v) || !is_file($file)) { http_response_code(404); exit; }
header('Content-Type: ' . (substr($v, -5) === '.webm' ? 'video/webm' : 'video/mp4'));
header('Content-Length: ' . filesize($file));
header('Cache-Control: public, max-age=31536000, immutable');
readfile($file);
