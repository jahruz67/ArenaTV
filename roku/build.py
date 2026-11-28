#!/usr/bin/env python3
"""Build the Roku sideload ZIP using shared settings and Python's standard library."""
import argparse
import contextlib
import io
import json
import os
from pathlib import Path
import runpy
import sys
import tempfile
from urllib.parse import urlsplit
import xml.etree.ElementTree as ET
from zipfile import ZIP_DEFLATED, ZipFile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from tools.project_config import load_config, render_roku


def http_url(value):
    parsed = urlsplit(value)
    if parsed.scheme not in ("http", "https") or not parsed.hostname:
        raise ValueError("Expected an absolute HTTP or HTTPS URL")
    return value.rstrip("/")


def build_package(output, bridge_url=None, settings=None):
    root = ROOT / 'roku'
    settings = load_config(build_version=os.environ.get('PPV_BUILD_VERSION')) if settings is None else settings
    output = Path(output).resolve()
    if output.suffix.lower() != '.zip':
        raise ValueError('Output must end in .zip')
    config = json.loads((root / 'config.json').read_text())
    config['apiUrl'] = settings['api.baseUrl'] + settings['api.streamsPath']
    http_url(config['apiUrl'])
    if bridge_url is not None:
        config['bridgeUrl'] = http_url(bridge_url)
    elif config.get('bridgeUrl'):
        config['bridgeUrl'] = http_url(config['bridgeUrl'])

    resources = ROOT / 'app/src/main/res'
    files = {
        'manifest': root / 'manifest',
        'images/channel-icon.png': resources / 'mipmap-xxxhdpi/ic_launcher.png',
        'images/splash.png': resources / 'drawable/tv_banner.png',
        'images/event-fallback.jpg': resources / 'drawable/img_sports_fallback.jpg',
        'fonts/inter.ttf': resources / 'font/inter.ttf',
        'fonts/space_grotesk.ttf': resources / 'font/space_grotesk.ttf',
        'fonts/jetbrains_mono.ttf': resources / 'font/jetbrains_mono.ttf',
    }
    for folder in ('source', 'components', 'images'):
        sources = sorted((root / folder).rglob('*'))
        if not any(source.is_file() for source in sources):
            raise ValueError(f'No files in {folder}')
        for source in sources:
            if source.is_file():
                files[source.relative_to(root).as_posix()] = source

    entries = {}
    for name, source in files.items():
        if source.resolve() == output:
            raise ValueError('Output must not overwrite a source file')
        if source.suffix in ('.xml', '.brs') or name == 'manifest':
            entries[name] = render_roku(source.read_text(), settings, source.suffix).encode('utf-8')
        else:
            entries[name] = source.read_bytes()
    # Generate palette-dependent textures in temporary storage, keeping source files untouched.
    with tempfile.TemporaryDirectory(prefix='ppvst-ui-') as asset_dir:
        generator = runpy.run_path(str(root / 'tools/generate-ui.py'))
        with contextlib.redirect_stdout(io.StringIO()):
            generator['generate'](Path(asset_dir), settings)
        for image in sorted(Path(asset_dir).glob('*.png')):
            entries['images/ui/' + image.name] = image.read_bytes()
    entries['config.json'] = (json.dumps(config, indent=2) + '\n').encode('utf-8')
    for name, data in entries.items():
        if name.endswith('.xml'):
            for node in ET.fromstring(data).iter():
                for value in node.attrib.values():
                    if value.startswith('pkg:/') and value[5:] not in entries:
                        raise ValueError(f'Missing package asset in {name}: {value}')

    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=output.parent, suffix='.zip', delete=False) as temp:
        temporary = Path(temp.name)
    try:
        with ZipFile(temporary, 'w', ZIP_DEFLATED) as archive:
            for name, data in entries.items():
                archive.writestr(name, data)
        with ZipFile(temporary) as archive:
            if archive.testzip() is not None:
                raise ValueError('ZIP integrity check failed')
        temporary.replace(output)
    finally:
        temporary.unlink(missing_ok=True)
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=ROOT / 'build/roku/ppvst-roku.zip')
    parser.add_argument('--bridge-url', help='Prefill the bridge address in this ZIP')
    args = parser.parse_args()
    output = build_package(args.output, args.bridge_url)
    print(f'Roku sideload package: {output}')
    print(f'Version: {load_config(build_version=os.environ.get("PPV_BUILD_VERSION"))["app.version"]}')


if __name__ == '__main__':
    main()
