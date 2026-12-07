from pathlib import Path
import hashlib
import urllib.parse
import base64
import concurrent.futures
import datetime
import json
import os
import re
import subprocess
import tempfile

base = 'https://api.github.com/repos/31danielhan/Novex-Launcher'
branch_path = '/git/ref/heads/release-1.1'
tag_path = '/git/ref/tags/v1.1.3'
tag = 'refs/tags/v1.1.3'
def git(*args):
    return subprocess.check_output(['git', *args])
token = os.environ["GH_TOKEN"]
config = ('header = ' + json.dumps('Authorization: Bearer ' + token) + '\n').encode()

def api(method, path, payload=None, missing=False):
    with tempfile.NamedTemporaryFile() as data:
        command = ['curl','--noproxy','*','-sS','--max-time','35','--config','-',
                   '-H','Accept: application/vnd.github+json','-H','X-GitHub-Api-Version: 2022-11-28',
                   '-X',method,'-w','\n%{http_code}',base+path]
        if payload is not None:
            data.write(json.dumps(payload).encode())
            data.flush()
            command += ['-H','Content-Type: application/json','--data-binary','@'+data.name]
        result = subprocess.run(command, input=config, stdout=subprocess.PIPE, check=True)
    body, code = result.stdout.rsplit(b'\n',1)
    if code == b'404' and missing:
        return None
    result = json.loads(body)
    if not code.startswith(b'2'):
        raise RuntimeError(f'{method} {path} returned {code.decode()}: {result.get("message","Unknown error")}')
    return result

def upload(oid):
    payload = {'encoding':'base64','content':base64.b64encode(git('cat-file','blob',oid)).decode()}
    result = api('POST','/git/blobs',payload)
    assert result['sha'] == oid

def person(line):
    name,email,time,zone = re.fullmatch(r'(.*) <([^>]+)> (\d+) ([+-]\d{4})',line).groups()
    tz = datetime.datetime.strptime(zone, '%z').tzinfo
    return dict(name=name,email=email,date=datetime.datetime.fromtimestamp(int(time),tz).isoformat())


work = Path('/tmp/novex-release-repair')
work.mkdir(exist_ok=True)
target = api('GET', '/releases/472338745')
source = api('GET', '/releases/472330307')
assert target['draft'] and source['draft'] and target['tag_name']=='v1.1.3'
source_manifest = json.loads('{\n  "version": "1.1.3",\n  "notes": "",\n  "pub_date": "2026-12-07T13:23:00.721Z",\n  "platforms": {\n    "linux-aarch64": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlRiWGlSckFTNFkxMkMxTk5mcGFQTlZqNTVkSzVYTmJncWRsQXcxWXZPZHRCbXpWRmI1MzZMS0tIcFF2c1o2cEg2MkxWSDZtMjFmN2Vwc1JadDN4RUE4PQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjQ5Njk4CWZpbGU6Tm92ZXggTGF1bmNoZXJfMS4xLjNfYWFyY2g2NC5BcHBJbWFnZQl2ZXJzaW9uOjEuMS4zCkxINWJTT1k5NHgyYTh4NEpxMVVXalFEUTRzYkhFSEwrWW94dVp3TGc3Y1pycDVNUmE0NTNyZDlZSmxFakphd0s0a1lKQ1pxQnBrQVViK1lJVnJ6cUNRPT0K",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_linux_aarch64.AppImage"\n    },\n    "linux-aarch64-appimage": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlRiWGlSckFTNFkxMkMxTk5mcGFQTlZqNTVkSzVYTmJncWRsQXcxWXZPZHRCbXpWRmI1MzZMS0tIcFF2c1o2cEg2MkxWSDZtMjFmN2Vwc1JadDN4RUE4PQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjQ5Njk4CWZpbGU6Tm92ZXggTGF1bmNoZXJfMS4xLjNfYWFyY2g2NC5BcHBJbWFnZQl2ZXJzaW9uOjEuMS4zCkxINWJTT1k5NHgyYTh4NEpxMVVXalFEUTRzYkhFSEwrWW94dVp3TGc3Y1pycDVNUmE0NTNyZDlZSmxFakphd0s0a1lKQ1pxQnBrQVViK1lJVnJ6cUNRPT0K",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_linux_aarch64.AppImage"\n    },\n    "linux-aarch64-deb": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlNIbW5vbll5eEVuK0dFdWZXSFgvTmJUYmUvMlpYQnlCM1NqanRQVmhTMmtPM0NxdFFrWDBvZVJXeW9YbmNKM3YzTlg3cmEyaHNNQjlwMEx3clljVHdzPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjQ5Njk4CWZpbGU6Tm92ZXggTGF1bmNoZXJfMS4xLjNfYXJtNjQuZGViCXZlcnNpb246MS4xLjMKa0dpVmtUL0xQNEJnL1pucUJVZTR4aHpwT29CRDRpVEgyeVlsbTlIYmQxam1sNWxGSllhd1NEMDdkcjN2VFJxeUZ3RzRMT20zMUQwNkZnWUtkeWxhREE9PQo=",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_linux_arm64.deb"\n    },\n    "linux-aarch64-rpm": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlJEOTg5NnUvbHlueVRhaXBhTWNackZqaU92M0tjRGJJODZFTTd6Y1ZGcEJlVHpHcjBYYmY4N0QyWnFaV1pPdzlXdU1iMVM2MzBMZk5GZU1Ga3dQTGcwPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjQ5Njk4CWZpbGU6Tm92ZXggTGF1bmNoZXItMS4xLjMtMS5hYXJjaDY0LnJwbQl2ZXJzaW9uOjEuMS4zCjQ3dk9Wc1Z6L1c5V2U3SEJtZWNjdTlTTE8xMmtXWW1XR05oTDhvbTJTQjBLMDBmdzhNdzBFMTBuWDlTZklQMGtFMUU2WS9NWU5qMlFVU2VMeUpNL0RnPT0K",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_linux_aarch64.rpm"\n    },\n    "linux-x86_64": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlZtSENUUkg2SWJBTjdSUkU2YzczcG5oTlVSZlVDUnNFUmNTV015aG40K2lNMnVXZ25JR3diS3lKN2FYUDRTSnlqRW9vdVNNR2M0MW04QmpKOW4rNWdrPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjQ5NzIxCWZpbGU6Tm92ZXggTGF1bmNoZXJfMS4xLjNfYW1kNjQuQXBwSW1hZ2UJdmVyc2lvbjoxLjEuMwpKbE04UllFTFN5QThTNmVzdzFObGZVSHNiaWRnYUtaQytuSElmOFVKVk1KQXE1bEVEYW5vUWhnN21QK0VvTXhvb09Jb2dTcWljS09uQ2VaNlVxZ3NEZz09Cg==",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_linux_amd64.AppImage"\n    },\n    "linux-x86_64-appimage": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlZtSENUUkg2SWJBTjdSUkU2YzczcG5oTlVSZlVDUnNFUmNTV015aG40K2lNMnVXZ25JR3diS3lKN2FYUDRTSnlqRW9vdVNNR2M0MW04QmpKOW4rNWdrPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjQ5NzIxCWZpbGU6Tm92ZXggTGF1bmNoZXJfMS4xLjNfYW1kNjQuQXBwSW1hZ2UJdmVyc2lvbjoxLjEuMwpKbE04UllFTFN5QThTNmVzdzFObGZVSHNiaWRnYUtaQytuSElmOFVKVk1KQXE1bEVEYW5vUWhnN21QK0VvTXhvb09Jb2dTcWljS09uQ2VaNlVxZ3NEZz09Cg==",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_linux_amd64.AppImage"\n    },\n    "linux-x86_64-deb": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRmY5M1FlUE9yZ05JQWduZW5jQmZudm1uc0lDd1duNFIrMzg4aERjenFLeWhSZlc5b1orRG42ZXBkZkN2Y0lSalhodWZ2d3V2V0dKNEM5L1R5bW9BK0FjPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjQ5NzIxCWZpbGU6Tm92ZXggTGF1bmNoZXJfMS4xLjNfYW1kNjQuZGViCXZlcnNpb246MS4xLjMKbjhQR0czZUswYmxKVGtzT0diNkZzU2FMY3pCSkNxRk0zdDV3RXIveTVubUFIYkNxOTByS2RtZ1plbXowOGQ2OTNVbVdzRkJLeUxrcEpOUTR6WjdsQmc9PQo=",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_linux_amd64.deb"\n    },\n    "linux-x86_64-rpm": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlZodmtvbW9oSVdRMGQ3K2tIbHVTR2lXMlR0UEZjcnhCNUEyMWk5RmFDM3E0REVuV09iSWErUzBZTFo4RXc4WDhtQUc0MXBpSXV3aERLczVKelkzR0FzPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjQ5NzIxCWZpbGU6Tm92ZXggTGF1bmNoZXItMS4xLjMtMS54ODZfNjQucnBtCXZlcnNpb246MS4xLjMKQjVTRXB0a2o2Q1JhbktqS0NhSk9tbGgzT3RneS9yanNsUjJzNVZ4RFRSaFhqdGlkMC9ERFh4aks2bE5uVnRaTkRUSHhJV2xpZ3dSYTl1REFJMXN5Qnc9PQo=",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_linux_x86_64.rpm"\n    },\n    "windows-x86_64": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRmNzbDVqTjl0MDgvZmt3OVc3TUpkY1UvdXU4K2NZZmVHT3RQUW4vV3B2dzJXRy9YWXc5aTg1NUVkQWllbXJSMmgvVGdBNzZBako1R1VJQWU3QS8reHdJPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjQ5Nzc3CWZpbGU6Tm92ZXggTGF1bmNoZXJfMS4xLjNfeDY0LXNldHVwLmV4ZQl2ZXJzaW9uOjEuMS4zCjBzMWJ3SVV2Q2JycXQxS3VnU0g2dkQ4VUhQOWNHZFVyUFQ0VGxjczhMenpHNjlrSWlzdlgxZXUzREpRTFBVSmw2bVR2eGs4Vjl6L1QvMVlzQ1lkZEN3PT0K",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_windows_x64-setup.exe"\n    },\n    "windows-x86_64-nsis": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRmNzbDVqTjl0MDgvZmt3OVc3TUpkY1UvdXU4K2NZZmVHT3RQUW4vV3B2dzJXRy9YWXc5aTg1NUVkQWllbXJSMmgvVGdBNzZBako1R1VJQWU3QS8reHdJPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjQ5Nzc3CWZpbGU6Tm92ZXggTGF1bmNoZXJfMS4xLjNfeDY0LXNldHVwLmV4ZQl2ZXJzaW9uOjEuMS4zCjBzMWJ3SVV2Q2JycXQxS3VnU0g2dkQ4VUhQOWNHZFVyUFQ0VGxjczhMenpHNjlrSWlzdlgxZXUzREpRTFBVSmw2bVR2eGs4Vjl6L1QvMVlzQ1lkZEN3PT0K",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_windows_x64-setup.exe"\n    }\n  }\n}')
target_manifest = json.loads('{\n  "version": "1.1.3",\n  "notes": "",\n  "pub_date": "2026-12-07T13:37:27.015Z",\n  "platforms": {\n    "darwin-aarch64": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlhyS0tsaHhGOVRKcmtFN0NMWStuWW5yUFJaRmNRa2x1Y09SUXJ1UGpUamYxWkFhRHFJbm52Nk1CWGp6NUl3TkU5NWhhcjIzU3pod25QeENvUUtIQmdrPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjUwMDk3CWZpbGU6Tm92ZXggTGF1bmNoZXIuYXBwLnRhci5negl2ZXJzaW9uOjEuMS4zCndkMkk2UzYzRDk3N2lpcEZWR1JKWGplb0ZJYU51VXQxY3J3aGhvSExhSXJHL3BhT2J5Vm1ZTkdhSVVQUHZDcUM0Rk1ORVhpbzlnK2RMNDNPSmJGM0FBPT0K",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_macos_universal.app.tar.gz"\n    },\n    "darwin-x86_64": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlhyS0tsaHhGOVRKcmtFN0NMWStuWW5yUFJaRmNRa2x1Y09SUXJ1UGpUamYxWkFhRHFJbm52Nk1CWGp6NUl3TkU5NWhhcjIzU3pod25QeENvUUtIQmdrPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjUwMDk3CWZpbGU6Tm92ZXggTGF1bmNoZXIuYXBwLnRhci5negl2ZXJzaW9uOjEuMS4zCndkMkk2UzYzRDk3N2lpcEZWR1JKWGplb0ZJYU51VXQxY3J3aGhvSExhSXJHL3BhT2J5Vm1ZTkdhSVVQUHZDcUM0Rk1ORVhpbzlnK2RMNDNPSmJGM0FBPT0K",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_macos_universal.app.tar.gz"\n    },\n    "darwin-aarch64-app": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlhyS0tsaHhGOVRKcmtFN0NMWStuWW5yUFJaRmNRa2x1Y09SUXJ1UGpUamYxWkFhRHFJbm52Nk1CWGp6NUl3TkU5NWhhcjIzU3pod25QeENvUUtIQmdrPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjUwMDk3CWZpbGU6Tm92ZXggTGF1bmNoZXIuYXBwLnRhci5negl2ZXJzaW9uOjEuMS4zCndkMkk2UzYzRDk3N2lpcEZWR1JKWGplb0ZJYU51VXQxY3J3aGhvSExhSXJHL3BhT2J5Vm1ZTkdhSVVQUHZDcUM0Rk1ORVhpbzlnK2RMNDNPSmJGM0FBPT0K",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_macos_universal.app.tar.gz"\n    },\n    "darwin-x86_64-app": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlhyS0tsaHhGOVRKcmtFN0NMWStuWW5yUFJaRmNRa2x1Y09SUXJ1UGpUamYxWkFhRHFJbm52Nk1CWGp6NUl3TkU5NWhhcjIzU3pod25QeENvUUtIQmdrPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjUwMDk3CWZpbGU6Tm92ZXggTGF1bmNoZXIuYXBwLnRhci5negl2ZXJzaW9uOjEuMS4zCndkMkk2UzYzRDk3N2lpcEZWR1JKWGplb0ZJYU51VXQxY3J3aGhvSExhSXJHL3BhT2J5Vm1ZTkdhSVVQUHZDcUM0Rk1ORVhpbzlnK2RMNDNPSmJGM0FBPT0K",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_macos_universal.app.tar.gz"\n    },\n    "windows-aarch64": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlFrNm5JQko1WDd6SnJmOUc0aTUxZDhnNTVNWUxFeTd5WDRTY0V4TUk4RzVPUE15MjV2WmxTSXNLbGJpLzd3Sm9SNDQ0TTBTcC9aTDdnOVVqVDBTY1FNPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjUwNjQ0CWZpbGU6Tm92ZXggTGF1bmNoZXJfMS4xLjNfYXJtNjQtc2V0dXAuZXhlCXZlcnNpb246MS4xLjMKWWo1YXo0YnMrOFp1MTNrd3BFQm5scWJ3L2JmL2x6NDk2QU5nRWQra3lyTFRseUJaMzhhVW1vU2kwL1paK1hQOGRDTzlIRGFJVFZMQW1uWUFNSXR1REE9PQo=",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_windows_arm64-setup.exe"\n    },\n    "windows-aarch64-nsis": {\n      "signature": "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUMW5FVzNnYnVRRlFrNm5JQko1WDd6SnJmOUc0aTUxZDhnNTVNWUxFeTd5WDRTY0V4TUk4RzVPUE15MjV2WmxTSXNLbGJpLzd3Sm9SNDQ0TTBTcC9aTDdnOVVqVDBTY1FNPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2NjUwNjQ0CWZpbGU6Tm92ZXggTGF1bmNoZXJfMS4xLjNfYXJtNjQtc2V0dXAuZXhlCXZlcnNpb246MS4xLjMKWWo1YXo0YnMrOFp1MTNrd3BFQm5scWJ3L2JmL2x6NDk2QU5nRWQra3lyTFRseUJaMzhhVW1vU2kwL1paK1hQOGRDTzlIRGFJVFZMQW1uWUFNSXR1REE9PQo=",\n      "url": "https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/Novex-Launcher_1.1.3_windows_arm64-setup.exe"\n    }\n  }\n}')
assert source_manifest['version'] == target_manifest['version'] == '1.1.3'
merged = {**target_manifest, 'platforms': {**source_manifest['platforms'], **target_manifest['platforms']}}
dest_assets = {a['name']: a for a in target['assets']}
source_assets = {a['name']: a for a in source['assets']}
upload_url = target['upload_url'].split('{',1)[0]
assert upload_url == 'https://uploads.github.com/repos/31danielhan/Novex-Launcher/releases/472338745/assets'

def upload(path, name):
    result = subprocess.run(['curl','--noproxy','*','-fsS','--max-time','200','--config','-',
        '-H','Accept: application/vnd.github+json','-H','Content-Type: application/octet-stream',
        '--data-binary','@'+str(path),upload_url+'?'+urllib.parse.urlencode({'name':name})],
        input=config,stdout=subprocess.PIPE,check=True)
    obj = json.loads(result.stdout)
    assert obj['name'] == name and obj['size'] == path.stat().st_size and obj['state'] == 'uploaded'
    if obj.get('digest'):
        assert obj['digest'] == 'sha256:'+hashlib.sha256(path.read_bytes()).hexdigest()
    return obj

def transfer(asset):
    name=asset['name']
    assert Path(name).name==name
    path=work/name
    blob=path.with_suffix(path.suffix+'.download')
    if not path.exists():
        subprocess.run(['curl','--noproxy','*','-fsSL','--max-time','180','--retry','2','--config','-',
                        '-H','Accept: application/octet-stream','-o',str(blob),asset['url']],
                       input=config,check=True)
        assert blob.stat().st_size == asset['size']
        blob.replace(path)
    if asset.get('digest'):
        assert asset['digest'] == 'sha256:'+hashlib.sha256(path.read_bytes()).hexdigest()
    result=upload(path,name)
    if asset.get('digest') and result.get('digest'):
        assert asset['digest']==result['digest']
    print('Copied',name,flush=True)
    return result

needed = [a for name,a in source_assets.items() if (name not in dest_assets or dest_assets[name]['state'] != 'uploaded') and name != 'latest.json']
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
    for asset in pool.map(transfer, needed):
        dest_assets[asset['name']]=asset

for platform, data in merged['platforms'].items():
    prefix='https://github.com/31danielhan/Novex-Launcher/releases/download/v1.1.3/'
    assert data['url'].startswith(prefix), platform
    name=data['url'].removeprefix(prefix)
    assert name in dest_assets and name+'.sig' in dest_assets, platform
file=work/'latest.json'
file.write_text(json.dumps(merged, indent=2)+'\n')
existing=dest_assets['latest.json']
replacement=upload(file,'latest-combined.json')
api('PATCH','/releases/assets/'+str(existing['id']),{'name':'latest-partial.json'})
api('PATCH','/releases/assets/'+str(replacement['id']),{'name':'latest.json'})
subprocess.run(['curl','--noproxy','*','-fsS','--max-time','15','--config','-','-X','DELETE',existing['url']],
               input=config,check=True)
if not target['body'] and source['body']:
    api('PATCH','/releases/'+str(target['id']),{'body':source['body']})
print('Consolidated updater manifest for', len(merged['platforms']), 'targets',flush=True)
