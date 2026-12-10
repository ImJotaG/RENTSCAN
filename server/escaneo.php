<?php
// La app sube el resultado de cada análisis (fallas, estado del check, batería, datos en vivo).
require __DIR__ . '/lib.php';
header('Content-Type: application/json; charset=utf-8');
exigir_clave_app();

$in = json_decode(file_get_contents('php://input', false, null, 0, 300000) ?: '', true);
if (!is_array($in)) { http_response_code(400); exit('{"error":"json"}'); }

$vin = strtoupper(trim((string)($in['vin'] ?? '')));
// Sin VIN: si la app mandó la matrícula del auto, se usa para encontrarlo
if (!vin_valido($vin) && !empty($in['matricula'])) $vin = vin_por_matricula((string)$in['matricula']) ?? '';
if (!vin_valido($vin)) $vin = 'SIN-VIN-' . substr(preg_replace('/[^A-Z0-9]/', '', strtoupper((string)($in['equipo'] ?? 'X'))), 0, 20);

$fallas = [];
foreach (array_slice((array)($in['fallas'] ?? []), 0, 100) as $f) {
    $fallas[] = [
        'codigo' => substr((string)($f['codigo'] ?? ''), 0, 12),
        'tipo' => substr((string)($f['tipo'] ?? ''), 0, 12),
        'descripcion' => substr((string)($f['descripcion'] ?? ''), 0, 200),
    ];
}
$live = [];
foreach (array_slice((array)($in['vivo'] ?? []), 0, 60, true) as $k => $v) $live[substr((string)$k, 0, 40)] = substr((string)$v, 0, 30);

$auto = leer_auto($vin);
array_unshift($auto['escaneos'], [
    'fecha' => date('Y-m-d H:i:s'),
    'equipo' => substr((string)($in['equipo'] ?? ''), 0, 60),
    'version' => substr((string)($in['version'] ?? ''), 0, 20),
    'accion' => substr((string)($in['accion'] ?? ''), 0, 40),
    'check' => isset($in['check']) ? (bool)$in['check'] : null,
    'bateria' => substr((string)($in['bateria'] ?? ''), 0, 12),
    'protocolo' => substr((string)($in['protocolo'] ?? ''), 0, 80),
    'fallas' => $fallas,
    'vivo' => $live,
]);
$auto['escaneos'] = array_slice($auto['escaneos'], 0, 100);
$auto['ultimo'] = date('Y-m-d H:i:s');
guardar_auto($auto);
echo json_encode(['ok' => true]);
