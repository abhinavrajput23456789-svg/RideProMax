<?php
declare(strict_types=1);
require __DIR__ . '/../src/Core.php';
require __DIR__ . '/../src/Api.php';
Env::load(__DIR__ . '/../.env');
date_default_timezone_set('UTC');
ini_set('display_errors', '0');
$uri = parse_url($_SERVER['REQUEST_URI'] ?? '/', PHP_URL_PATH) ?: '/';
$pos = strpos($uri, '/api/v1/');
$path = $pos === false ? '' : substr($uri, $pos + 8);
Api::dispatch($_SERVER['REQUEST_METHOD'] ?? 'GET', $path, (string)file_get_contents('php://input'));
