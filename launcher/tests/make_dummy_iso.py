#!/usr/bin/env python3
"""Create a mini dummy ISO9660 image (self-made, not game data) for the
IsoDisc test: PVD sector 16, root dir sector 18, SYSTEM.CNF sector 19."""
import struct, sys

def dir_record(lba, size, name, is_dir=False):
    nb = name.encode('ascii')
    rec_len = 33 + len(nb) + (0 if len(nb) % 2 else 1)
    r = bytearray(rec_len)
    r[0] = rec_len
    struct.pack_into('<I', r, 2, lba); struct.pack_into('>I', r, 6, lba)
    struct.pack_into('<I', r, 10, size); struct.pack_into('>I', r, 14, size)
    r[25] = 2 if is_dir else 0
    struct.pack_into('<H', r, 28, 1); struct.pack_into('>H', r, 30, 1)
    r[32] = len(nb); r[33:33+len(nb)] = nb
    return bytes(r)

def make_iso(path, cnf_text):
    cnf = cnf_text.encode('ascii') if cnf_text is not None else b''
    sectors = [bytearray(2048) for _ in range(20)]
    pvd = sectors[16]
    pvd[0] = 1; pvd[1:6] = b'CD001'; pvd[6] = 1
    struct.pack_into('<I', pvd, 40, 20); struct.pack_into('>I', pvd, 44, 20)
    struct.pack_into('<H', pvd, 128, 2048); struct.pack_into('>H', pvd, 130, 2048)
    root_rec = dir_record(18, 2048, '\x00', is_dir=True)
    pvd[156:156+len(root_rec)] = root_rec
    term = sectors[17]; term[0] = 255; term[1:6] = b'CD001'; term[6] = 1
    root = sectors[18]
    recs = dir_record(18, 2048, '\x00', True) + dir_record(18, 2048, '\x01', True)
    if cnf_text is not None:
        recs += dir_record(19, len(cnf), 'SYSTEM.CNF;1')
    root[:len(recs)] = recs
    if cnf_text is not None:
        sectors[19][:len(cnf)] = cnf
    with open(path, 'wb') as f:
        for s in sectors: f.write(s)

if __name__ == '__main__':
    make_iso(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None)
