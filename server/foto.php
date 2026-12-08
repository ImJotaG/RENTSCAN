<?php
// Sirve la foto de un modelo (son fotos genéricas de modelos, sin datos privados).
require __DIR__ . '/lib.php';
$slug = preg_replace('/[^a-z0-9-]/', '', (string)($_GET['m'] ?? ''));
$file = FOTOS_DIR . "/$slug.jpg";
if ($slug === '' || !is_file($file)) { http_response_code(404); exit; }
header('Content-Type: image/jpeg');
header('Cache-Control: public, max-age=86400');
header('Content-Length: ' . filesize($file));
readfile($file);
