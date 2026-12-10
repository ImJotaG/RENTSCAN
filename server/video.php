<?php
// Sirve los videos y las fotos de los botones del launcher.
require __DIR__ . '/lib.php';
$v = basename((string)($_GET['v'] ?? ''));
$file = VIDEOS_DIR . '/' . $v;
if ($v === '' || !preg_match('/\.(mp4|webm|jpg)$/', $v) || !is_file($file)) { http_response_code(404); exit; }
$tipos = ['mp4' => 'video/mp4', 'webm' => 'video/webm', 'jpg' => 'image/jpeg'];
header('Content-Type: ' . $tipos[pathinfo($v, PATHINFO_EXTENSION)]);
header('Content-Length: ' . filesize($file));
header('Cache-Control: public, max-age=31536000, immutable');
readfile($file);
