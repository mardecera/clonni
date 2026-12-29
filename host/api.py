"""Interfaz privada de la instancia local. No publica ADB ni acepta rutas."""
import json
import logging
import re
import secrets
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = 8765


class LocalApi(ThreadingHTTPServer):
    allow_reuse_address = False

    def __init__(self, engine, port=PORT):
        self.engine = engine
        self.token = secrets.token_urlsafe(32)
        super().__init__(("127.0.0.1", port), Handler)


class Handler(BaseHTTPRequestHandler):
    timeout = 10
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):
        pass  # No registrar cabeceras ni parámetros del cliente.

    def reply(self, status, obj):
        data = json.dumps(obj, ensure_ascii=False).encode()
        logging.debug("%s %d", self.command, status)
        self.send_response(status)
        if status >= 400:
            self.send_header("Connection", "close")
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def handle_api(self):
        actual = self.headers.get("Authorization", "").encode()
        expected = ("Bearer " + self.server.token).encode()
        if not secrets.compare_digest(actual, expected):
            return self.reply(401, {"error": "Sesión inválida; reconecta el controlador"})
        engine = self.server.engine
        if self.command == "GET" and self.path == "/v1/state":
            return self.reply(200, engine.state())
        if self.command != "POST":
            return self.reply(404, {"error": "Ruta no encontrada"})
        try:
            size = int(self.headers.get("Content-Length", "0"))
            if size < 0 or size > 4096 or self.headers.get("Transfer-Encoding"):
                return self.reply(413, {"error": "Petición no admitida"})
            body = json.loads(self.rfile.read(size)) if size else {}
            if not isinstance(body, dict):
                raise ValueError("Se requiere un objeto JSON")
            if self.path == "/v1/instances":
                if set(body) != {"appId", "name"}:
                    raise ValueError("Indica solo appId y name")
                key = engine.create(body["appId"], body["name"])
                return self.reply(201, {"id": key})
            match = re.fullmatch(r"/v1/instances/([a-f0-9]{32})/(open|stop)", self.path)
            if match and not body:
                engine.submit(*match.groups())
                return self.reply(202, {})
            self.reply(404, {"error": "Ruta o acción no disponible"})
        except KeyError:
            self.reply(404, {"error": "Copia no encontrada"})
        except (ValueError, RecursionError) as exc:
            self.reply(400, {"error": str(exc)})
        except (BrokenPipeError, ConnectionResetError):
            return
        except Exception:
            logging.exception("No se pudo procesar la petición")
            self.reply(500, {"error": "Error del servicio local"})

    do_GET = do_POST = handle_api
