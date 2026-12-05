# tiny random qwen35moe (3 gated-delta-net layers + 1 attention layer, 32 experts top-4, Q8_0 experts)
import sys, numpy as np
import os; sys.path.insert(0, os.path.join(os.environ.get('LLAMA_DIR', 'third_party/llama.cpp'), 'gguf-py'))
import gguf
from gguf import GGUFWriter, GGUFReader, GGMLQuantizationType as Q
rng=np.random.default_rng(7)
arch='qwen35moe'
E,H,KV,HD,L,NE,K,FFE=256,4,2,64,4,32,4,64
DS,NG,DTR,CK=32,2,4,4
w=GGUFWriter(sys.argv[1],arch)
w.add_context_length(1024); w.add_embedding_length(E); w.add_block_count(L); w.add_feed_forward_length(FFE*K)
w.add_head_count(H); w.add_head_count_kv(KV); w.add_key_length(HD); w.add_value_length(HD)
w.add_layer_norm_rms_eps(1e-6); w.add_rope_freq_base(10000000.0); w.add_rope_dimension_count(HD//4)
w.add_array(f'{arch}.rope.dimension_sections',[2,3,3,0])
w.add_expert_count(NE); w.add_expert_used_count(K); w.add_expert_feed_forward_length(FFE); w.add_expert_shared_feed_forward_length(FFE)
w.add_uint32(f'{arch}.ssm.conv_kernel',CK); w.add_uint32(f'{arch}.ssm.inner_size',DTR*DS); w.add_uint32(f'{arch}.ssm.state_size',DS)
w.add_uint32(f'{arch}.ssm.time_step_rank',DTR); w.add_uint32(f'{arch}.ssm.group_count',NG); w.add_uint32(f'{arch}.full_attention_interval',4)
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
def T(name,shape,q=None,scale=0.05,pos=False,neg=False):
    a=(rng.standard_normal(shape[::-1])*scale).astype(np.float32)
    if pos: a=(1.0+np.abs(rng.standard_normal(shape[::-1])*0.3)).astype(np.float32)
    if neg: a=(-np.abs(rng.standard_normal(shape[::-1]))-0.5).astype(np.float32)
    if q==Q.Q8_0: w.add_tensor(name,gguf.quants.quantize(a,Q.Q8_0),raw_dtype=Q.Q8_0)
    elif q==Q.F16: w.add_tensor(name,a.astype(np.float16))
    else: w.add_tensor(name,a)
T('token_embd.weight',(E,V),Q.F16,0.5); T('output_norm.weight',(E,),pos=True); T('output.weight',(E,V),Q.F16,0.1)
kd=DS*NG; vd=DS*DTR
for i in range(L):
    b=f'blk.{i}.'
    T(b+'attn_norm.weight',(E,),pos=True); T(b+'post_attention_norm.weight',(E,),pos=True)
    if (i+1)%4!=0:
        T(b+'attn_qkv.weight',(E,kd*2+vd)); T(b+'attn_gate.weight',(E,vd)); T(b+'ssm_conv1d.weight',(CK,kd*2+vd),scale=0.3)
        T(b+'ssm_dt.bias',(DTR,),scale=0.1); T(b+'ssm_a',(DTR,),neg=True); T(b+'ssm_beta.weight',(E,DTR)); T(b+'ssm_alpha.weight',(E,DTR))
        T(b+'ssm_norm.weight',(DS,),pos=True); T(b+'ssm_out.weight',(vd,E))
    else:
        T(b+'attn_q.weight',(E,HD*H*2)); T(b+'attn_k.weight',(E,HD*KV)); T(b+'attn_v.weight',(E,HD*KV)); T(b+'attn_output.weight',(HD*H,E))
        T(b+'attn_q_norm.weight',(HD,),pos=True); T(b+'attn_k_norm.weight',(HD,),pos=True)
    T(b+'ffn_gate_inp.weight',(E,NE),None,0.3)
    T(b+'ffn_gate_exps.weight',(E,FFE,NE),Q.Q8_0); T(b+'ffn_up_exps.weight',(E,FFE,NE),Q.Q8_0); T(b+'ffn_down_exps.weight',(FFE,E,NE),Q.Q8_0)
    T(b+'ffn_gate_inp_shexp.weight',(E,)); T(b+'ffn_gate_shexp.weight',(E,FFE),Q.Q8_0); T(b+'ffn_up_shexp.weight',(E,FFE),Q.Q8_0); T(b+'ffn_down_shexp.weight',(FFE,E),Q.Q8_0)
w.write_header_to_file(); w.write_kv_data_to_file(); w.write_tensors_to_file(); w.close()
print('ok',V)
