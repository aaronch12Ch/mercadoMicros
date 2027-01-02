"""Crea los usuarios y datos de prueba del ambiente qa. Se puede correr varias veces.

Solo habla con la copia local (localhost): no puede tocar la app publicada.
La contraseña es la de mentira que ya trae compose.yml.
"""
import json
import re
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

API = 'http://localhost:18080/api/v1'
MAIL = 'http://localhost:8025/api/v1'
PASSWORD = 'local-only-password'
TERMS = '2026-12-31'
ADMIN, WORKER, COURIER, CLIENT = (f'{name}@example.test' for name in ('admin', 'local', 'repartidor', 'cliente'))
MARKET = 'Mercado QA'
# Un solo "aparato", para poder volver a entrar sin haber salido.
DEVICE = 'SeedQa'


def send(method, url, body=None, token=None, raw=None, kind='application/json'):
    """Hace una petición HTTP.

    Recibe método, dirección y, opcionales, cuerpo, token, bytes y tipo de contenido.
    Devuelve el JSON de la respuesta, o None si no trae; lanza RuntimeError si falla.
    """
    data = raw if raw is not None else (None if body is None else json.dumps(body).encode())
    request = urllib.request.Request(url, data=data, method=method)
    if data is not None:
        request.add_header('Content-Type', kind)
    if token:
        request.add_header('Authorization', 'Bearer ' + token)
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            payload = response.read()
    except urllib.error.HTTPError as error:
        raise RuntimeError(f'{method} {url}: {error.code} {error.read()[:300]!r}') from None
    return json.loads(payload) if payload[:1] in (b'{', b'[') else None


def api(method, path, **options):
    """Como send, pero recibe solo la ruta de la API local."""
    return send(method, API + path, **options)


def mailbox(address):
    """Recibe un correo y devuelve la dirección para buscar sus mensajes en Mailpit."""
    return MAIL + '/search?query=' + urllib.parse.quote(f'to:{address}')


def last_mail(address):
    """Recibe un correo y devuelve su último mensaje; espera hasta 40 segundos."""
    for _ in range(40):
        found = send('GET', mailbox(address))['messages']
        if found:
            return send('GET', f"{MAIL}/message/{found[0]['ID']}")
        time.sleep(1)
    raise RuntimeError('No llegó el correo a ' + address)


def link_token(address):
    """Recibe un correo y devuelve el código del enlace que le llegó."""
    return re.search(r'href="[^"]*#([^"]+)"', last_mail(address)['HTML']).group(1)


def login(address):
    """Recibe un correo de prueba, entra con el código que llega y devuelve el token de sesión."""
    send('DELETE', mailbox(address))
    challenge = api('POST', '/auth/login', body={'email': address, 'password': PASSWORD, 'deviceId': DEVICE})
    code = re.search(r'\b\d{6}\b', last_mail(address)['Text']).group(0)
    body = {'challengeId': challenge['challengeId'], 'code': code, 'deviceId': DEVICE}
    return api('POST', '/auth/login/verify', body=body)['token']


def listed(data):
    """Recibe una respuesta de la API y devuelve su lista, venga paginada o no."""
    return data['content'] if isinstance(data, dict) else data


def find(items, **wanted):
    """Recibe una lista y los valores buscados; devuelve el primer elemento que coincide, o None."""
    return next((item for item in items if all(item.get(key) == value for key, value in wanted.items())), None)


def upload_letter(token, stall_id):
    """Recibe el token del administrador y el id de un local, y le sube una carta de prueba."""
    mark = uuid.uuid4().hex
    fields = {'ownerType': 'STALL', 'ownerId': stall_id, 'signer': 'Persona de Prueba', 'signedOn': TERMS}
    body = ''.join(f'--{mark}\r\nContent-Disposition: form-data; name="{key}"\r\n\r\n{value}\r\n' for key, value in fields.items())
    body += f'--{mark}\r\nContent-Disposition: form-data; name="file"; filename="carta.pdf"\r\n\r\n%PDF-1.4\r\n--{mark}--\r\n'
    api('POST', '/media/letters', token=token, raw=body.encode(), kind=f'multipart/form-data; boundary={mark}')


def account(admin, address, name, role):
    """Crea la cuenta si no existe.

    Recibe el token del administrador, correo, nombre y rol; devuelve el usuario.
    """
    user = find(listed(api('GET', '/users', token=admin)), email=address)
    if user is None:
        api('POST', '/users', token=admin, body={'name': name, 'email': address, 'role': role})
        api('POST', '/auth/activate', body={'token': link_token(address), 'password': PASSWORD})
        user = find(listed(api('GET', '/users', token=admin)), email=address)
    return user


def main():
    """Crea todos los usuarios y datos de prueba y comprueba que las cuentas entran."""
    admin = login(ADMIN)
    worker = account(admin, WORKER, 'Local QA', 'WORKER')
    account(admin, COURIER, 'Repartidor QA', 'COURIER')
    if find(listed(api('GET', '/users', token=admin)), email=CLIENT) is None:
        api('POST', '/auth/register', body={'name': 'Cliente QA', 'email': CLIENT, 'phone': '5500000000',
                                            'password': PASSWORD, 'acceptedTerms': TERMS})
        api('POST', '/auth/activate', body={'token': link_token(CLIENT)})

    zone = find(listed(api('GET', '/zones')), name='Zona QA') or api(
        'POST', '/zones', token=admin, body={'name': 'Zona QA', 'deliveryFee': 25})
    market = find(listed(api('GET', '/markets')), name=MARKET) or api('POST', '/markets', token=admin, body={
        'zoneId': zone['id'], 'name': MARKET, 'address': 'Calle de Prueba 1',
        'latitude': 19.39, 'longitude': -99.09, 'photos': []})
    stall = find(listed(api('GET', f"/stalls?marketId={market['id']}", token=admin)), name='Frutas QA')
    if stall is None:
        stall = api('POST', '/stalls', token=admin, body={'marketId': market['id'], 'name': 'Frutas QA', 'number': '1'})
        upload_letter(admin, stall['id'])
        api('PUT', f"/stalls/{stall['id']}/authorization", token=admin)
    if worker['id'] not in api('GET', f"/stalls/{stall['id']}/members", token=admin):
        api('POST', f"/stalls/{stall['id']}/members", token=admin, body={'userId': worker['id']})

    category = find(listed(api('GET', '/categories')), name='Frutas QA') or api(
        'POST', '/categories', token=admin, body={'name': 'Frutas QA'})
    product = find(listed(api('GET', '/products')), name='Manzana QA') or api(
        'POST', '/products', token=admin, body={'categoryId': category['id'], 'name': 'Manzana QA', 'unit': 'KILOGRAM'})
    local = login(WORKER)
    if not listed(api('GET', f"/stalls/{stall['id']}/products")):
        api('POST', f"/stalls/{stall['id']}/products", token=local,
            body={'productId': product['id'], 'quality': 'FIRST', 'price': 40, 'available': True})
    api('PUT', f"/stalls/{stall['id']}/open", token=local, body={'open': True})
    api('PUT', f"/stalls/{stall['id']}/reward-program", token=local, body={'pesosPerPoint': 10, 'active': True})
    api('PUT', '/payment-account', token=admin,
        body={'clabe': '002010077777777771', 'bank': 'Banco de prueba', 'holder': 'Titular de prueba'})

    courier = login(COURIER)
    api('PUT', '/deliveries/availability', token=courier, body={'available': True, 'zoneId': zone['id']})
    for address in (ADMIN, WORKER, COURIER):
        # Se sale al terminar: cada cuenta admite una sola sesión y hay que dejarla libre.
        api('POST', '/auth/logout', token=login(address))
        send('DELETE', mailbox(address))
        print('Entra bien:', address)
    # Al cliente solo se le comprueba la contraseña: terminar el acceso ocuparía uno de sus dos teléfonos.
    api('POST', '/auth/login', body={'email': CLIENT, 'password': PASSWORD, 'deviceId': DEVICE})
    send('DELETE', mailbox(CLIENT))
    print('Contraseña correcta:', CLIENT)


if __name__ == '__main__':
    main()
