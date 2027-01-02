#!/usr/bin/env python3
import re, pathlib, sys

root = pathlib.Path(__file__).resolve().parents[1]
patch = (root / 'patches/uml/hostlink/0001-um-dev-hostlink-sockets-fds-and-memory-of-the-host-f.patch').read_text()
test = (root / 'guest/v0-hostlink-test/hostlink_v0_test.c').read_text()

# Extract driver defines from patch UAPI block
def grab(src, name):
    m = re.search(rf'^[+#]?\s*#define\s+{re.escape(name)}\s+(.+)$', src, re.M)
    if not m: raise SystemExit(f'MISSING {name}')
    return m.group(1).strip()

# Driver
d_connect = grab(patch, 'HOSTLINK_CONNECT')
d_memory = grab(patch, 'HOSTLINK_MEMORY')
d_send = grab(patch, 'HOSTLINK_SEND')
d_recv = grab(patch, 'HOSTLINK_RECEIVE')
d_max = grab(patch, 'HOSTLINK_MAX_FDS')
# struct sizes
dm = re.search(r'struct hostlink_connect \{.*?char name\[(\d+)\];[^\n]*\n[\s+]*__u32 type;.*?\};', patch, re.S)
if not dm: raise SystemExit('MISSING driver hostlink_connect')
d_name_len = int(dm.group(1))
# hostlink_msg fields
if not re.search(r'struct hostlink_msg \{.*?__u64 data;[^\n]*\n[\s+]*__u32 size;[^\n]*\n[\s+]*__u32 fd_count;[^\n]*\n[\s+]*__s32 fds\[HOSTLINK_MAX_FDS\];[^\n]*\n[\s+]*__u32 flags;[^\n]*\n[\s+]*__u32 reserved;.*?\};', patch, re.S):
    raise SystemExit('MISSING/CHANGED driver hostlink_msg layout')

# Test
t_connect = grab(test, 'HOSTLINK_CONNECT')
t_memory = grab(test, 'HOSTLINK_MEMORY')
t_send = grab(test, 'HOSTLINK_SEND')
t_recv = grab(test, 'HOSTLINK_RECEIVE')
t_max = grab(test, 'HOSTLINK_MAX_FDS')
tm = re.search(r'struct hostlink_connect \{.*?char name\[(\d+)\];[^\n]*\n\s*uint32_t type;.*?\};', test, re.S)
if not tm: raise SystemExit('MISSING test hostlink_connect')
t_name_len = int(tm.group(1))
if not re.search(r'struct hostlink_msg \{.*?uint64_t data;[^\n]*\n\s*uint32_t size;[^\n]*\n\s*uint32_t fd_count;[^\n]*\n\s*int32_t fds\[HOSTLINK_MAX_FDS\];[^\n]*\n\s*uint32_t flags;[^\n]*\n\s*uint32_t reserved;.*?\};', test, re.S):
    raise SystemExit('MISSING/CHANGED test hostlink_msg layout')

# Normalize driver macros to numeric by evaluating with known constants
# We compare semantic fields rather than textual macro form.
def eval_ioctl(expr, name_len, max_fds):
    # expr like _IOW('h', 0xe0, struct hostlink_connect)
    m = re.match(r"_IOW\('h',\s*(0x[0-9a-fA-F]+|\d+),\s*struct hostlink_connect\)", expr)
    if m: nr=int(m.group(1),0); size=name_len+4; return ('W', 0x68, nr, size)
    m = re.match(r"_IOW\('h',\s*(0x[0-9a-fA-F]+|\d+),\s*__u64\)", expr)
    if m: nr=int(m.group(1),0); return ('W', 0x68, nr, 8)
    m = re.match(r"_IOW\('h',\s*(0x[0-9a-fA-F]+|\d+),\s*struct hostlink_msg\)", expr)
    if m: nr=int(m.group(1),0); size=8+4+4+4*max_fds+4+4; return ('W', 0x68, nr, size)
    m = re.match(r"_IOWR\('h',\s*(0x[0-9a-fA-F]+|\d+),\s*struct hostlink_msg\)", expr)
    if m: nr=int(m.group(1),0); size=8+4+4+4*max_fds+4+4; return ('WR', 0x68, nr, size)
    raise SystemExit(f'Unparsed driver ioctl: {expr}')

def eval_test_ioctl(expr, name_len, max_fds):
    m = re.match(r"_IOW\('h',\s*(0x[0-9a-fA-F]+|\d+),\s*struct hostlink_connect\)", expr)
    if m: nr=int(m.group(1),0); size=name_len+4; return ('W', 0x68, nr, size)
    m = re.match(r"_IOW\('h',\s*(0x[0-9a-fA-F]+|\d+),\s*uint64_t\)", expr)
    if m: nr=int(m.group(1),0); return ('W', 0x68, nr, 8)
    m = re.match(r"_IOW\('h',\s*(0x[0-9a-fA-F]+|\d+),\s*struct hostlink_msg\)", expr)
    if m: nr=int(m.group(1),0); size=8+4+4+4*max_fds+4+4; return ('W', 0x68, nr, size)
    m = re.match(r"_IOWR\('h',\s*(0x[0-9a-fA-F]+|\d+),\s*struct hostlink_msg\)", expr)
    if m: nr=int(m.group(1),0); size=8+4+4+4*max_fds+4+4; return ('WR', 0x68, nr, size)
    raise SystemExit(f'Unparsed test ioctl: {expr}')

# numeric encoding Linux
IOC_NRBITS=8; IOC_TYPEBITS=8; IOC_SIZEBITS=14; IOC_DIRBITS=2
IOC_NRSHIFT=0; IOC_TYPESHIFT=IOC_NRSHIFT+IOC_NRBITS; IOC_SIZESHIFT=IOC_TYPESHIFT+IOC_TYPEBITS; IOC_DIRSHIFT=IOC_SIZESHIFT+IOC_SIZEBITS
IOC_WRITE=1; IOC_READ=2
def enc(tup):
    d,t,nr,size=tup
    direction = IOC_WRITE if d=='W' else (IOC_READ|IOC_WRITE)
    return (direction<<IOC_DIRSHIFT)|(t<<IOC_TYPESHIFT)|(nr<<IOC_NRSHIFT)|(size<<IOC_SIZESHIFT)

checks = [
    ('HOSTLINK_MAX_FDS', d_max, t_max),
    ('name_len', str(d_name_len), str(t_name_len)),
    ('CONNECT', hex(enc(eval_ioctl(d_connect,d_name_len,int(d_max)))), hex(enc(eval_test_ioctl(t_connect,t_name_len,int(t_max))))),
    ('MEMORY',  hex(enc(eval_ioctl(d_memory,d_name_len,int(d_max)))),  hex(enc(eval_test_ioctl(t_memory,t_name_len,int(t_max))))),
    ('SEND',    hex(enc(eval_ioctl(d_send,d_name_len,int(d_max)))),    hex(enc(eval_test_ioctl(t_send,t_name_len,int(t_max))))),
    ('RECEIVE', hex(enc(eval_ioctl(d_recv,d_name_len,int(d_max)))),    hex(enc(eval_test_ioctl(t_recv,t_name_len,int(t_max))))),
]
ok=True
for name,d,t in checks:
    if d!=t:
        print(f'MISMATCH {name}: driver={d} test={t}')
        ok=False
    else:
        print(f'OK {name}={d}')
sys.exit(0 if ok else 1)
