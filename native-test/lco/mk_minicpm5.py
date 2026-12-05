import sys, numpy as np
import os; sys.path.insert(0, os.path.join(os.environ.get('LLAMA_DIR', 'third_party/llama.cpp'), 'gguf-py'))
import gguf
from gguf import GGUFWriter, GGUFReader, GGMLQuantizationType as Q
rng=np.random.default_rng(1)
arch='minicpm5_moe'
E,H,KV,HD,L,NE,K,FFE,FF=256,4,2,64,6,32,4,128,512
w=GGUFWriter(sys.argv[1],arch)
w.add_context_length(512); w.add_embedding_length(E); w.add_block_count(L); w.add_feed_forward_length(FF)
w.add_head_count(H); w.add_head_count_kv(KV); w.add_key_length(HD); w.add_value_length(HD)
w.add_layer_norm_rms_eps(1e-6); w.add_rope_freq_base(10000.0)
w.add_leading_dense_block_count(1); w.add_expert_feed_forward_length(FFE); w.add_expert_shared_count(1)
w.add_expert_weights_scale(2.5); w.add_expert_weights_norm(True); w.add_expert_gating_func(gguf.ExpertGatingFuncType.SIGMOID)
w.add_expert_count(NE); w.add_expert_used_count(K)
r=GGUFReader(os.path.join(os.environ.get('LLAMA_DIR', 'third_party/llama.cpp'), 'models/ggml-vocab-gpt-2.gguf'))
V=None
for f in r.fields.values():
    if not f.name.startswith('tokenizer.'): continue
    t=f.types[0]
    if t==gguf.GGUFValueType.ARRAY:
        st=f.types[-1]
        if st==gguf.GGUFValueType.STRING: val=[bytes(f.parts[i]).decode('utf-8',errors='surrogateescape') for i in f.data]
        else: val=[f.parts[i].tolist()[0] for i in f.data]
        w.add_key_value(f.name,val,t,sub_type=st)
        if f.name=='tokenizer.ggml.tokens': V=len(val)
    elif t==gguf.GGUFValueType.STRING: w.add_key_value(f.name,bytes(f.parts[-1]).decode(),t)
    else: w.add_key_value(f.name,f.parts[-1].tolist()[0],t)
def T(name,shape,q=None,scale=0.05,pos=False):
    a=(rng.standard_normal(shape[::-1])*scale).astype(np.float32)
    if pos: a=(1.0+np.abs(rng.standard_normal(shape[::-1])*0.5)).astype(np.float32)
    if q==Q.Q8_0:
        w.add_tensor(name,gguf.quants.quantize(a,Q.Q8_0),raw_dtype=Q.Q8_0)
    elif q==Q.F16: w.add_tensor(name,a.astype(np.float16))
    else: w.add_tensor(name,a)
T('token_embd.weight',(E,V),Q.F16,0.5); T('output_norm.weight',(E,),pos=True); T('output.weight',(E,V),Q.F16,0.1)
for i in range(L):
    b=f'blk.{i}.'
    T(b+'attn_norm.weight',(E,),pos=True); T(b+'attn_q.weight',(E,H*HD),Q.Q8_0); T(b+'attn_k.weight',(E,KV*HD),Q.Q8_0)
    T(b+'attn_v.weight',(E,KV*HD),Q.Q8_0); T(b+'attn_output.weight',(H*HD,E),Q.Q8_0); T(b+'attn_gate.weight',(E,H*HD),Q.Q8_0)
    T(b+'ffn_norm.weight',(E,),pos=True)
    if i<1:
        T(b+'ffn_gate.weight',(E,FF),Q.Q8_0); T(b+'ffn_up.weight',(E,FF),Q.Q8_0); T(b+'ffn_down.weight',(FF,E),Q.Q8_0)
    else:
        T(b+'ffn_gate_inp.weight',(E,NE),None,0.3); T(b+'exp_probs_b.bias',(NE,),None,0.01)
        T(b+'ffn_gate_exps.weight',(E,FFE,NE),Q.Q8_0); T(b+'ffn_up_exps.weight',(E,FFE,NE),Q.Q8_0); T(b+'ffn_down_exps.weight',(FFE,E,NE),Q.Q8_0)
        T(b+'ffn_gate_shexp.weight',(E,FFE),Q.Q8_0); T(b+'ffn_up_shexp.weight',(E,FFE),Q.Q8_0); T(b+'ffn_down_shexp.weight',(FFE,E),Q.Q8_0)
w.write_header_to_file(); w.write_kv_data_to_file(); w.write_tensors_to_file(); w.close()
print('ok',V)
# trained-predictor gguf (as exported for convert_les_gguf.py --predictor)
pw=GGUFWriter(sys.argv[2],'minicpm5_moe_predictor')
for i in range(1,L):
    a=(rng.standard_normal((NE,E))*0.3).astype(np.float32); pw.add_tensor(f'blk.{i}.ffn_gate_inp_pred.weight',a)
    a=(rng.standard_normal((NE,E))*0.1).astype(np.float32); pw.add_tensor(f'blk.{i}.ffn_gate_inp_pred_prev.weight',a)
pw.write_header_to_file(); pw.write_kv_data_to_file(); pw.write_tensors_to_file(); pw.close()
print('pred ok')
