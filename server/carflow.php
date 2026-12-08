<?php
/**
 * Consulta la ficha de un vehículo en CarFlow (sixt.hxapps.com) a partir del chasis.
 * Pasos, igual que en el navegador:
 *   1. Login (hlogin) con usuario y contraseña de CarFlow.
 *   2. En el menú (hmenu) se carga el chasis en el filtro.
 *   3. La lista de vehículos (hselveh2) trae el código interno del auto.
 *   4. La ficha (hinsveh?CODIGO) tiene todos los datos.
 * Cada paso guarda su respuesta en storage/carflow/ para poder diagnosticar.
 */
require_once __DIR__ . '/lib.php';

class CarFlow
{
    const BASE = 'https://sixt.hxapps.com/sixtcfe/servlet/';
    private string $user;
    private string $pass;
    private string $basic;      // "usuario:clave" de la ventanita del navegador (acceso al sitio)
    private string $jar;
    private string $dbg;
    public array $pasos = [];   // diagnóstico: paso => resumen

    public function __construct(string $user, string $pass, string $basicUser, string $basicPass)
    {
        $this->user = $user;
        $this->pass = $pass;
        $this->basic = $basicUser . ':' . $basicPass;
        $this->dbg = STORAGE . '/carflow';
        if (!is_dir($this->dbg)) mkdir($this->dbg, 0750, true);
        $this->jar = $this->dbg . '/cookies.txt';
    }

    private function pedir(string $paso, string $path, ?array $post = null, string $referer = ''): string
    {
        $ch = curl_init(self::BASE . $path);
        $opts = [
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_FOLLOWLOCATION => true,
            CURLOPT_COOKIEJAR => $this->jar,
            CURLOPT_COOKIEFILE => $this->jar,
            CURLOPT_HTTPAUTH => CURLAUTH_BASIC,
            CURLOPT_USERPWD => $this->basic,
            CURLOPT_TIMEOUT => 40,
            CURLOPT_ENCODING => '',
            CURLOPT_USERAGENT => 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36',
            CURLOPT_HTTPHEADER => array_filter([
                'Accept: text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
                'Accept-Language: es-UY,es;q=0.9',
                $referer ? 'Referer: ' . self::BASE . $referer : null,
                $post !== null ? 'Origin: https://sixt.hxapps.com' : null,
            ]),
        ];
        if ($post !== null) {
            $opts[CURLOPT_POST] = true;
            $opts[CURLOPT_POSTFIELDS] = http_build_query($post);
        }
        curl_setopt_array($ch, $opts);
        $html = (string)curl_exec($ch);
        $code = curl_getinfo($ch, CURLINFO_HTTP_CODE);
        $err = curl_error($ch);
        curl_close($ch);
        file_put_contents($this->dbg . "/$paso.html", $html);
        $this->pasos[$paso] = "HTTP $code · " . strlen($html) . ' bytes' . ($err ? " · $err" : '');
        if ($code === 401) throw new RuntimeException('El sitio rechazó el acceso web (usuario/clave de la ventanita del navegador)');
        if ($html === '') throw new RuntimeException("CarFlow no respondió en el paso $paso ($err)");
        return $html;
    }

    /** Todos los campos de un formulario GeneXus, como los mandaría el navegador. */
    public static function campos(string $html): array
    {
        $out = [];
        if (preg_match_all('/<input\b[^>]*>/i', $html, $m)) {
            foreach ($m[0] as $tag) {
                if (!preg_match('/\bname="([^"]+)"/i', $tag, $n)) continue;
                $type = preg_match('/\btype="([^"]+)"/i', $tag, $t) ? strtolower($t[1]) : 'text';
                if (in_array($type, ['button', 'submit', 'image', 'reset', 'file'], true)) continue;
                if (in_array($type, ['checkbox', 'radio'], true) && !preg_match('/\bchecked\b/i', $tag)) continue;
                $v = preg_match('/\bvalue="([^"]*)"/i', $tag, $vv) ? html_entity_decode($vv[1], ENT_QUOTES, 'UTF-8') : '';
                $out[$n[1]] = $v;
            }
        }
        if (preg_match_all('/<select\b[^>]*\bname="([^"]+)"[^>]*>(.*?)<\/select>/is', $html, $m, PREG_SET_ORDER)) {
            foreach ($m as $s) {
                $val = '';
                if (preg_match('/<option\b[^>]*\bselected\b[^>]*\bvalue="([^"]*)"/i', $s[2], $o)
                    || preg_match('/<option\b[^>]*\bvalue="([^"]*)"[^>]*\bselected\b/i', $s[2], $o)
                    || preg_match('/<option\b[^>]*\bvalue="([^"]*)"/i', $s[2], $o)) {
                    $val = html_entity_decode($o[1], ENT_QUOTES, 'UTF-8');
                }
                $out[$s[1]] = $val;
            }
        }
        if (preg_match_all('/<textarea\b[^>]*\bname="([^"]+)"[^>]*>(.*?)<\/textarea>/is', $html, $m, PREG_SET_ORDER)) {
            foreach ($m as $t) $out[$t[1]] = html_entity_decode($t[2], ENT_QUOTES, 'UTF-8');
        }
        return $out;
    }

    /** Texto visible de la opción elegida en un select (ej. la marca "CHANGAN"). */
    private static function opcion(string $html, string $name): string
    {
        if (!preg_match('/<select\b[^>]*\bname="' . preg_quote($name, '/') . '"[^>]*>(.*?)<\/select>/is', $html, $m)) return '';
        if (preg_match('/<option\b[^>]*\bselected\b[^>]*>([^<]*)/i', $m[1], $o)) {
            return trim(html_entity_decode($o[1], ENT_QUOTES, 'UTF-8'));
        }
        return '';
    }

    private static function esLogin(string $html): bool
    {
        return stripos($html, 'name="_USUPAS"') !== false;
    }

    public function login(): void
    {
        $html = $this->pedir('1-login-form', 'hlogin');
        if (!self::esLogin($html)) return; // ya había sesión
        $f = self::campos($html);
        $f['_EventName'] = 'EENTER.';
        $f['_USUID'] = $this->user;
        $f['_USUPAS'] = $this->pass;
        $f['BUTTON1'] = 'Iniciar';
        $html = $this->pedir('2-login', 'hlogin', $f, 'hlogin');
        if (self::esLogin($html)) {
            throw new RuntimeException('No se pudo entrar a CarFlow: revisar usuario y contraseña');
        }
    }

    /** Devuelve la ficha del vehículo o null si no existe en CarFlow. */
    public function buscarPorChasis(string $vin): ?array
    {
        $this->login();

        // 2. Pasar el menú a "Vehículos" y cargar el chasis en el filtro
        $menu = $this->pedir('3-menu', 'hmenu', null, 'hlogin');
        if (self::esLogin($menu)) throw new RuntimeException('La sesión de CarFlow se cerró');
        $f = self::campos($menu);
        $f['_EventName'] = 'EVEHICULOS.CLICK.';
        $f['_EventGridId'] = '';
        $f['_EventRowId'] = '';
        $menu = $this->pedir('3b-vehiculos', 'hmenu', $f, 'hmenu');
        $f = self::campos($menu);
        $f['_VEHCHASIS'] = $vin;
        $f['_EventName'] = 'E_CIUCODCOMBO.CLICK.';
        $f['_EventGridId'] = '';
        $f['_EventRowId'] = '';
        $this->pedir('4-filtro', 'hmenu', $f, 'hmenu');

        // 3. Lista de vehículos filtrada: sacar el código interno
        $lista = $this->pedir('5-lista', 'hselveh2', null, 'hmenu');
        $filas = self::filasLista($lista);
        if (!$filas) return null;
        $codigos = array_keys($filas);

        // 4. Abrir la ficha y confirmar que el chasis coincide
        foreach (array_slice($codigos, 0, 3) as $cod) {
            $ficha = $this->pedir('6-ficha', 'hinsveh?' . $cod, null, 'hselveh2');
            $c = self::campos($ficha);
            if (strtoupper(trim($c['_VEHCHASIS'] ?? '')) === $vin) {
                return self::leerFicha($ficha, $c) + $filas[$cod];
            }
        }
        throw new RuntimeException('CarFlow devolvió vehículos, pero ninguno con ese chasis (el filtro no se aplicó)');
    }

    /**
     * Filas de la lista de vehículos (hselveh2): por cada código interno, su situación actual.
     * Si está alquilado trae el cliente, el número de afectación y la fecha de entrada prevista.
     */
    public static function filasLista(string $html): array
    {
        $out = [];
        if (!preg_match_all('/<tr class="Grid(?:Odd|Even)".*?<\/tr>/s', $html, $rows)) return $out;
        foreach ($rows[0] as $r) {
            $v = [];
            if (preg_match_all('/<input type="hidden" name="_([A-Z0-9]+)_\d+" value="([^"]*)"/', $r, $m, PREG_SET_ORDER)) {
                foreach ($m as $x) $v[$x[1]] = trim(html_entity_decode($x[2], ENT_QUOTES, 'UTF-8'));
            }
            $cod = $v['VEHCOD'] ?? (preg_match('/levanto\((\d+)\)/', $r, $l) ? $l[1] : null);
            if (!$cod) continue;
            $afe = $v['AFEID'] ?? '';
            $out[$cod] = [
                'cliente' => $v['AFENOMBRE'] ?? '',
                'afectacion' => ($afe !== '' && $afe !== '0') ? $afe : '',
                'salida_prevista' => self::fecha($v['AFEFECSAL'] ?? ''),
                'entrada_prevista' => self::fecha($v['AFEFECENT'] ?? ''),
                'oficina_codigo' => $v['OFICIN1'] ?? '',
                'ubicacion' => $v['VEHLUGACTUAL1'] ?? '',
            ];
        }
        return $out;
    }

    private static function fecha(string $s): string
    {
        $s = trim($s);
        return preg_match('/^\d\d\/\d\d\/\d\d/', $s) ? $s : '';
    }

    private static function leerFicha(string $html, array $c): array
    {
        return [
            'codigo' => $c['_VEHCOD'] ?? '',
            'matricula' => trim($c['_VEHMATR'] ?? ''),
            'marca' => self::opcion($html, '_MARCOD'),
            'modelo' => self::opcion($html, '_MODCOD'),
            'version' => self::opcion($html, '_MPARCOD'),
            'anio' => trim($c['_VEHANIO'] ?? ''),
            'color' => self::opcion($html, '_COLCOD'),
            'combustible' => self::opcion($html, '_COMCOD'),
            'caja' => self::opcion($html, '_VEHAUTMAN'),
            'traccion' => self::opcion($html, '_VEHTRAC'),
            'tipo' => self::opcion($html, '_VEHTIPO'),
            'km' => (int)round((float)($c['_VEHKMS'] ?? 0)),
            'oficina' => self::opcion($html, '_OFICOD'),
            'estado' => self::opcion($html, '_ESTIDAUX'),
            'motor' => trim($c['_VEHNROMOTOR'] ?? ''),
            'padron' => trim($c['_VEHPADRON'] ?? ''),
            'intendencia' => trim($c['_VEHINTENDENCIA'] ?? ''),
            'empresa' => trim($c['_VEHEMP'] ?? ''),
            'aseguradora' => self::opcion($html, '_VEHASEGURADORA'),
            'cobertura' => self::opcion($html, '_VEHCOBERTURA'),
            'poliza' => trim($c['_VEHPOL'] ?? ''),
            'poliza_vence' => self::fecha($c['_VEHPOLFECTER'] ?? ''),
            'gps' => self::opcion($html, '_VEHGPS'),
            'observaciones' => trim($c['_VEHOBS'] ?? ''),
            'consultado' => date('d/m/Y H:i'),
        ];
    }
}

/**
 * Datos de CarFlow para un VIN, guardados en el auto. Se vuelven a consultar
 * si tienen más de 12 horas o si se pide forzar.
 */
function carflow_para(string $vin, bool $forzar = false): array
{
    $auto = leer_auto($vin);
    $cf = $auto['carflow'] ?? null;
    $viejo = !$cf || (time() - ($auto['carflow_ts'] ?? 0)) > 12 * 3600;
    if (!$forzar && !$viejo) return $auto;

    $a = ajustes();
    if (empty($a['carflow_user']) || empty($a['carflow_pass']) || empty($a['web_user'])) {
        $auto['carflow_error'] = 'Falta cargar el usuario de CarFlow en el panel (Ajustes)';
        return $auto;
    }
    try {
        $cfw = new CarFlow($a['carflow_user'], $a['carflow_pass'], $a['web_user'], $a['web_pass'] ?? '');
        $ficha = $cfw->buscarPorChasis($vin);
        $auto['carflow'] = $ficha;
        $auto['carflow_ts'] = time();
        $auto['carflow_error'] = $ficha ? null : 'Ese chasis no está en CarFlow';
    } catch (Throwable $ex) {
        $auto['carflow_error'] = $ex->getMessage();
        $auto['carflow_pasos'] = $cfw->pasos ?? [];
    }
    guardar_auto($auto);
    return $auto;
}
