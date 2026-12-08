<?php
// Sirve fotos de modelos y logos de marcas (imágenes genéricas, sin datos privados).
require __DIR__ . '/lib.php';
// ?m=modelo (foto JPG) o ?l=marca (logo PNG)
$logo = isset($_GET['l']);
$slug = preg_replace('/[^a-z0-9-]/', '', (string)($_GET[$logo ? 'l' : 'm'] ?? ''));
$file = $logo ? LOGOS_DIR . "/$slug.png" : FOTOS_DIR . "/$slug.jpg";
if ($slug === '' || !is_file($file)) { http_response_code(404); exit; }
header('Content-Type: ' . ($logo ? 'image/png' : 'image/jpeg'));
header('Cache-Control: public, max-age=86400');
header('Content-Length: ' . filesize($file));
readfile($file);
