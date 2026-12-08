<?php
// Recibe el registro que manda la app y lo guarda como archivo de texto.
require __DIR__ . '/config.php';
header('Content-Type: application/json; charset=utf-8');

if (!hash_equals(RENTSCAN_KEY, $_SERVER['HTTP_X_KEY'] ?? '')) {
    sleep(2); // frena intentos de adivinar la clave
    http_response_code(401);
    exit('{"error":"clave"}');
}
$text = file_get_contents('php://input', false, null, 0, 500000);
if ($text === false || trim($text) === '') {
    http_response_code(400);
    exit('{"error":"vacio"}');
}
if (!is_dir(REGISTROS_DIR)) mkdir(REGISTROS_DIR, 0750, true);

$name = date('Ymd-His') . '-' . bin2hex(random_bytes(3)) . '.txt';
file_put_contents(REGISTROS_DIR . '/' . $name, $text);

// Guardar solo los últimos 300
$files = glob(REGISTROS_DIR . '/*.txt');
rsort($files);
foreach (array_slice($files, 300) as $old) unlink($old);

echo json_encode(['ok' => true, 'id' => basename($name, '.txt')]);
