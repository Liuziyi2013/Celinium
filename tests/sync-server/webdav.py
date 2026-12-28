"""Run the WebDAV integration fixture on loopback with disposable test files only."""
import argparse
from pathlib import Path

from cheroot import wsgi
from wsgidav.fs_dav_provider import FilesystemProvider
from wsgidav.wsgidav_app import WsgiDAVApp


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path, help='Dedicated scratch directory')
    root = parser.parse_args().directory.resolve()
    root.mkdir(parents=True, exist_ok=True)
    host, port = '127.0.0.1', 18080
    config = {
        'host': host, 'port': port,
        'provider_mapping': {'/dav': FilesystemProvider(str(root), readonly=False)},
        'http_authenticator': {'domain_controller': None, 'accept_basic': True,
                               'accept_digest': False, 'default_to_digest': False},
        'simple_dc': {'user_mapping': {'*': {'celinium': {'password': 'test-password'}}}},
        'verbose': 0, 'logging': {'enable': False}, 'property_manager': False,
        'lock_storage': False, 'dir_browser': {'enable': False},
    }
    server = wsgi.Server((host, port), WsgiDAVApp(config), numthreads=8)
    print(f'WebDAV test root http://{host}:{port}/dav', flush=True)
    try:
        server.start()
    except KeyboardInterrupt:
        server.stop()


if __name__ == '__main__':
    main()
