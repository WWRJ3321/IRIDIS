# writes corrupted variants of an LCO file for the refusal tests (tiny models only)
import sys, json
import os; sys.path.insert(0, os.path.join(os.environ.get('LLAMA_DIR', 'third_party/llama.cpp'), 'gguf-py'))
import numpy as np
from gguf import GGUFReader, GGUFWriter, GGUFValueType, GGMLQuantizationType
src, outdir = sys.argv[1], sys.argv[2]
r = GGUFReader(src)
arch = str(r.fields['general.architecture'].contents())
layout = json.loads(str(r.fields['les.moe.layout'].contents()))
def write(name, kv_mod=None, tensor_mod=None):
    w = GGUFWriter(f'{outdir}/{name}.gguf', arch, use_temp_file=False)
    w.add_custom_alignment(4096)
    for k, f in r.fields.items():
        if k in ('general.architecture','general.alignment') or k.startswith('GGUF.'): continue
        vt = f.types[0]; st = f.types[-1] if vt == GGUFValueType.ARRAY else None
        v = f.contents()
        if kv_mod and k in kv_mod:
            v = kv_mod[k]
            if v is None: continue
        w.add_key_value(k, v, vt, sub_type=st)
    for t in r.tensors:
        data, dt = t.data, t.tensor_type
        if tensor_mod and t.name in tensor_mod: data, dt = tensor_mod[t.name](data, dt)
        w.add_tensor(t.name, data, raw_shape=data.shape, raw_dtype=dt)
    w.write_header_to_file(); w.write_kv_data_to_file(); w.write_tensors_to_file(); w.close()
def L(mod):
    l = json.loads(json.dumps(layout)); mod(l); return json.dumps(l)
def g(l, i=0): return l['layers'][i]['groups'][0]
write('unknown_requires', {'les.moe.requires': ['moe.expert_major_packed_v1', 'moe.future_capability_v9']})
write('bad_version', {'les.moe.version': 2})
write('bad_json', {'les.moe.layout': '{"layout": "expert_major_packed", "layers": [ {'})
write('bad_stride', {'les.moe.layout': L(lambda l: g(l).__setitem__('expert_stride', g(l)['expert_stride'] + 32))})
write('stride_unaligned', {'les.moe.layout': L(lambda l: g(l).__setitem__('expert_stride', g(l)['expert_stride'] + 16))})
def oob(l):
    t = g(l, 1)['tensors'][2]; t['offset_in_expert'] = g(l, 1)['expert_stride'] - 32
write('oob_offset', {'les.moe.layout': L(oob)})
write('family_misaligned', {'les.moe.layout': L(lambda l: g(l)['tensors'][1].__setitem__('offset_in_expert', g(l)['tensors'][1]['offset_in_expert'] + 8))})
write('count_mismatch', {'les.moe.layout': L(lambda l: l['layers'][0].__setitem__('n_expert', l['layers'][0]['n_expert'] - 1))})
write('nff_mismatch', {'les.moe.layout': L(lambda l: l['layers'][2].__setitem__('n_ff_exp', 64))})
write('missing_carrier', {'les.moe.layout': L(lambda l: g(l, 3).__setitem__('tensor_name', 'blk.4.nope.weight'))})
write('unknown_family', {'les.moe.layout': L(lambda l: g(l)['tensors'][0].__setitem__('tensor_family', 'ffn_magic_exps'))})
write('bad_alignment', {'les.moe.layout': L(lambda l: l.__setitem__('alignment', 1000))})
write('no_layout', {'les.moe.layout': None})
def as_f(data, dt):
    return np.frombuffer(data.tobytes()[:data.nbytes // 2 * 2], dtype=np.float16).reshape(data.shape[:-1] + (data.shape[-1] // 2,)), GGMLQuantizationType.F16
write('carrier_not_i8', tensor_mod={'blk.3.moe_exps_packed.weight': as_f})
print('ok')
