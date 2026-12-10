<?php
// Funciones comunes del servidor RentScan (guarda todo en archivos, sin base de datos).
require_once __DIR__ . '/config.php';

const STORAGE = __DIR__ . '/storage';
const AUTOS_DIR = STORAGE . '/autos';     // un JSON por VIN
const FOTOS_DIR = STORAGE . '/fotos';     // una foto por modelo
const LOGOS_DIR = STORAGE . '/logos';     // un logo por marca (PNG)
const VIDEOS_DIR = STORAGE . '/videos';   // videos de los botones del launcher
const LAUNCHER_FILE = STORAGE . '/launcher.json';
const AJUSTES_FILE = STORAGE . '/ajustes.json';

function e($s): string
{
    return htmlspecialchars((string)$s, ENT_QUOTES, 'UTF-8');
}

function leer_json(string $file, $default = [])
{
    if (!is_file($file)) return $default;
    $d = json_decode((string)file_get_contents($file), true);
    return is_array($d) ? $d : $default;
}

function guardar_json(string $file, $data): void
{
    if (!is_dir(dirname($file))) mkdir(dirname($file), 0750, true);
    file_put_contents($file, json_encode($data, JSON_UNESCAPED_UNICODE | JSON_PRETTY_PRINT), LOCK_EX);
}

/** Ajustes que se cargan desde el panel (usuario de CarFlow, contraseña del panel). */
function ajustes(): array
{
    return leer_json(AJUSTES_FILE, []);
}

function guardar_ajustes(array $a): void
{
    guardar_json(AJUSTES_FILE, $a);
}

/** Valida la clave de 4 números que manda la app. */
function exigir_clave_app(): void
{
    if (!hash_equals(RENTSCAN_KEY, $_SERVER['HTTP_X_KEY'] ?? '')) {
        sleep(2);
        http_response_code(401);
        header('Content-Type: application/json');
        exit('{"error":"clave"}');
    }
}

function vin_valido(string $vin): bool
{
    return (bool)preg_match('/^[A-HJ-NPR-Z0-9]{17}$/', $vin);
}

function auto_file(string $vin): string
{
    return AUTOS_DIR . '/' . $vin . '.json';
}

function leer_auto(string $vin): array
{
    return leer_json(auto_file($vin), ['vin' => $vin, 'carflow' => null, 'escaneos' => []]);
}

function guardar_auto(array $auto): void
{
    guardar_json(auto_file($auto['vin']), $auto);
}

/** Clave para la foto de un modelo: "HUNTER REEV 4X4 ELITE" -> "hunter-reev-4x4-elite". */
function modelo_slug(string $modelo): string
{
    $s = strtolower(trim($modelo));
    $s = iconv('UTF-8', 'ASCII//TRANSLIT//IGNORE', $s) ?: $s;
    return trim(preg_replace('/[^a-z0-9]+/', '-', $s), '-');
}

/** Nombre del modelo de un auto: el de CarFlow, o si no hay, el código del VIN. */
function modelo_de(array $auto): string
{
    $cf = $auto['carflow'] ?? null;
    if ($cf && !empty($cf['modelo'])) return trim(($cf['marca'] ?? '') . ' ' . $cf['modelo']);
    return 'VIN ' . substr($auto['vin'], 0, 8);
}

/** Marca del auto: la de CarFlow, o la que deduce la app por el VIN. */
function marca_de(array $auto): string
{
    return trim($auto['carflow']['marca'] ?? $auto['marca_vin'] ?? '');
}

function logo_de(string $marca): ?string
{
    $slug = modelo_slug($marca);
    return ($slug !== '' && is_file(LOGOS_DIR . "/$slug.png")) ? $slug : null;
}

function foto_de(array $auto): ?string
{
    $slug = modelo_slug(modelo_de($auto));
    return is_file(FOTOS_DIR . "/$slug.jpg") ? $slug : null;
}

/** URL pública de la foto (foto.php la sirve sin clave: son fotos de modelos, no datos). */
function url_base(): string
{
    // Siempre https en el hosting (Android no deja bajar por http); http solo en pruebas locales
    $host = $_SERVER['HTTP_HOST'] ?? 'localhost';
    $local = preg_match('/^(localhost|127\.|\[::1\])/', $host);
    $https = $local ? 'http' : 'https';
    $dir = rtrim(str_replace('\\', '/', dirname($_SERVER['SCRIPT_NAME'])), '/');
    return $https . '://' . ($_SERVER['HTTP_HOST'] ?? 'localhost') . $dir;
}

/** "abc 1234", "ABC-1234" -> "ABC1234" */
function normalizar_matricula(string $m): string
{
    return preg_replace('/[^A-Z0-9]/', '', strtoupper($m));
}

/** VIN de un auto por su matrícula exacta, o null. */
function vin_por_matricula(string $mat): ?string
{
    $q = normalizar_matricula($mat);
    if (strlen($q) < 4) return null;
    foreach (glob(AUTOS_DIR . '/*.json') ?: [] as $f) {
        $a = leer_json($f);
        if (normalizar_matricula($a['carflow']['matricula'] ?? '') === $q && vin_valido($a['vin'] ?? '')) return $a['vin'];
    }
    return null;
}

/** Escaneos que llegaron sin VIN (uno por tablet). */
function archivos_sin_vin(): array
{
    return glob(AUTOS_DIR . '/SIN-VIN-*.json') ?: [];
}

/** Botones del launcher. Si nunca se guardó, los de fábrica (iguales a los de la app). */
function launcher_config(): array
{
    $def = ['pin' => '1234', 'tiles' => [
        ['id' => 'escanear', 'titulo' => 'Escanear', 'subtitulo' => 'Fallas, airbag y datos en vivo', 'tipo' => 'app', 'destino' => 'com.imjotag.rentscan', 'video' => ''],
        ['id' => 'rentwork', 'titulo' => 'RentWork', 'subtitulo' => 'Reportes y taller', 'tipo' => 'web', 'destino' => '', 'video' => ''],
        ['id' => 'danios', 'titulo' => 'Fotos de daños', 'subtitulo' => 'Revisión del auto', 'tipo' => 'web', 'destino' => '', 'video' => ''],
        ['id' => 'camara', 'titulo' => 'Cámara', 'subtitulo' => 'Sacar una foto', 'tipo' => 'camara', 'destino' => '', 'video' => ''],
    ]];
    $c = leer_json(LAUNCHER_FILE, $def);
    if (empty($c['tiles'])) $c['tiles'] = $def['tiles'];
    return $c + $def;
}
