<?php
// La app busca un auto por matrícula (para autos que no informan el VIN).
require __DIR__ . '/lib.php';
header('Content-Type: application/json; charset=utf-8');
exigir_clave_app();

$q = normalizar_matricula((string)($_GET['matricula'] ?? ''));
if (strlen($q) < 3) exit('{"autos":[]}');
$out = [];
foreach (glob(AUTOS_DIR . '/*.json') ?: [] as $f) {
    $a = leer_json($f);
    $m = normalizar_matricula($a['carflow']['matricula'] ?? '');
    if ($m === '' || strpos($m, $q) === false) continue;
    $out[] = ['vin' => $a['vin'], 'matricula' => $a['carflow']['matricula'], 'modelo' => modelo_de($a), 'exacta' => $m === $q];
    if (count($out) >= 8) break;
}
usort($out, fn($x, $y) => $y['exacta'] <=> $x['exacta']);
echo json_encode(['autos' => $out], JSON_UNESCAPED_UNICODE);
