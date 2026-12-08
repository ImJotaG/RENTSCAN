<?php
// La app pide los datos de un auto por VIN: ficha de CarFlow y foto del modelo.
require __DIR__ . '/carflow.php';
header('Content-Type: application/json; charset=utf-8');
exigir_clave_app();

$vin = strtoupper(trim((string)($_GET['vin'] ?? '')));
if (!vin_valido($vin)) { http_response_code(400); exit('{"error":"vin"}'); }

$auto = carflow_para($vin);
// Marca que deduce la app por el VIN (sirve si CarFlow no responde)
$mv = trim((string)($_GET['marca'] ?? ''));
if ($mv !== '' && ($auto['marca_vin'] ?? '') !== $mv) { $auto['marca_vin'] = substr($mv, 0, 40); guardar_auto($auto); }
$logo = logo_de(marca_de($auto));
$cf = $auto['carflow'] ?? null;
$foto = foto_de($auto);
echo json_encode([
    'vin' => $vin,
    'marca' => $cf['marca'] ?? null,
    'modelo' => $cf['modelo'] ?? null,
    'anio' => $cf['anio'] ?? null,
    'matricula' => $cf['matricula'] ?? null,
    'color' => $cf['color'] ?? null,
    'km' => $cf['km'] ?? null,
    'combustible' => $cf['combustible'] ?? null,
    'oficina' => $cf['oficina'] ?? null,
    'estado' => $cf['estado'] ?? null,
    'cliente' => ($cf['cliente'] ?? '') ?: null,
    'afectacion' => ($cf['afectacion'] ?? '') ?: null,
    'devolucion' => ($cf['entrada_prevista'] ?? '') ?: null,
    'foto' => $foto ? url_base() . '/foto.php?m=' . $foto : null,
    'logo' => $logo ? url_base() . '/foto.php?l=' . $logo : null,
    'error' => $auto['carflow_error'] ?? null,
], JSON_UNESCAPED_UNICODE);
