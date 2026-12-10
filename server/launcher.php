<?php
// Configuración del launcher de la tablet (botones, links, videos y PIN). Se edita en el panel.
require __DIR__ . '/lib.php';
header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store');
$c = launcher_config();
foreach ($c['tiles'] as &$t) {
    $t['video'] = !empty($t['video']) && is_file(VIDEOS_DIR . '/' . $t['video'])
        ? url_base() . '/video.php?v=' . rawurlencode($t['video']) : '';
    $t['foto'] = !empty($t['foto']) && is_file(VIDEOS_DIR . '/' . $t['foto'])
        ? url_base() . '/video.php?v=' . rawurlencode($t['foto']) : '';
}
echo json_encode($c, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
