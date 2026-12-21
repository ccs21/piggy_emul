use cranelift_codegen::ir::{types::*, AbiParam, InstBuilder, MemFlagsData, condcodes::IntCC, Signature};
use cranelift_codegen::isa::CallConv;
use cranelift_codegen::settings::{self, Configurable};
use cranelift_frontend::{FunctionBuilder, FunctionBuilderContext};
use cranelift_module::{Module, Linkage};
use cranelift_object::{ObjectBuilder, ObjectModule};
use std::time::Instant;
use std::fmt::Write;

// synthetic ARM-ish stream: rd = rn op rm, loads/stores through mem_read/mem_write calls, a branch every 8
fn rng(s: &mut u64) -> u32 { *s ^= *s << 13; *s ^= *s >> 7; *s ^= *s << 17; *s as u32 }

fn main() {
    let funcs: usize = std::env::args().nth(1).and_then(|a| a.parse().ok()).unwrap_or(60);
    let per: usize = 100; // instructions per function -> 6000 total
    let opt = std::env::args().nth(2).unwrap_or("speed".into());
    let mut flags = settings::builder();
    flags.set("opt_level", &opt).unwrap();
    let isa = cranelift_codegen::isa::lookup_by_name("aarch64-unknown-linux-gnu").unwrap().finish(settings::Flags::new(flags)).unwrap();
    let mut module = ObjectModule::new(ObjectBuilder::new(isa, "x", cranelift_module::default_libcall_names()).unwrap());
    let mut rsig = Signature::new(CallConv::AppleAarch64); rsig.call_conv = CallConv::SystemV;
    rsig.params.push(AbiParam::new(I64)); rsig.params.push(AbiParam::new(I32)); rsig.returns.push(AbiParam::new(I32));
    let mut wsig = Signature::new(CallConv::SystemV);
    wsig.params.push(AbiParam::new(I64)); wsig.params.push(AbiParam::new(I32)); wsig.params.push(AbiParam::new(I32));
    let rd = module.declare_function("mem_read", Linkage::Import, &rsig).unwrap();
    let wr = module.declare_function("mem_write", Linkage::Import, &wsig).unwrap();
    let mut c = String::from("#include <stdint.h>\ntypedef struct{uint32_t r[16];uint32_t n,z,c,v;} Ctx;\nuint32_t mem_read(Ctx*,uint32_t);void mem_write(Ctx*,uint32_t,uint32_t);\n");
    let mut s = 0x12345u64;
    let mut fctx = FunctionBuilderContext::new();
    let mut ctx = module.make_context();
    let t = Instant::now();
    for f in 0..funcs {
        let mut sig = Signature::new(CallConv::SystemV); sig.params.push(AbiParam::new(I64));
        let id = module.declare_function(&format!("f{f}"), Linkage::Export, &sig).unwrap();
        ctx.func.signature = sig;
        let mut b = FunctionBuilder::new(&mut ctx.func, &mut fctx);
        let rr = module.declare_func_in_func(rd, b.func);
        let ww = module.declare_func_in_func(wr, b.func);
        let blocks: Vec<_> = (0..per / 8 + 1).map(|_| b.create_block()).collect();
        b.append_block_params_for_function_params(blocks[0]);
        b.switch_to_block(blocks[0]);
        let p = b.block_params(blocks[0])[0];
        writeln!(c, "void f{f}(Ctx*ctx){{").unwrap();
        let mf = MemFlagsData::trusted();
        for i in 0..per {
            let blk = i / 8;
            if i % 8 == 0 && i > 0 {
                writeln!(c, "L{blk}:;").unwrap();
                b.switch_to_block(blocks[blk]);
            }
            let (d, n, m) = ((rng(&mut s) % 13) as i32, (rng(&mut s) % 13) as i32, (rng(&mut s) % 13) as i32);
            let k = rng(&mut s) % 10;
            let vn = b.ins().load(I32, mf, p, n * 4); let vm = b.ins().load(I32, mf, p, m * 4);
            let v = match k {
                0 => { writeln!(c, " ctx->r[{d}]=mem_read(ctx,ctx->r[{n}]+ctx->r[{m}]);").unwrap(); let a=b.ins().iadd(vn,vm); let call=b.ins().call(rr,&[p,a]); b.inst_results(call)[0] }
                1 => { writeln!(c, " mem_write(ctx,ctx->r[{n}],ctx->r[{m}]);").unwrap(); b.ins().call(ww,&[p,vn,vm]); continue_v(&mut b) }
                2 => { writeln!(c, " ctx->r[{d}]=ctx->r[{n}]-ctx->r[{m}]; ctx->z=ctx->r[{d}]==0; ctx->n=ctx->r[{d}]>>31;").unwrap(); let v=b.ins().isub(vn,vm); let z=b.ins().icmp_imm(IntCC::Equal,v,0); let z=b.ins().uextend(I32,z); b.ins().store(mf,z,p,68); let nn=b.ins().ushr_imm(v,31); b.ins().store(mf,nn,p,64); v }
                3 => { writeln!(c, " ctx->r[{d}]=ctx->r[{n}]<<{};", k).unwrap(); b.ins().ishl_imm(vn, k as i64) }
                4 => { writeln!(c, " ctx->r[{d}]=ctx->r[{n}]*ctx->r[{m}];").unwrap(); b.ins().imul(vn,vm) }
                _ => { writeln!(c, " ctx->r[{d}]=ctx->r[{n}]+ctx->r[{m}];").unwrap(); b.ins().iadd(vn,vm) }
            };
            if k != 1 { b.ins().store(mf, v, p, d * 4); }
            if i % 8 == 7 {
                let next = blocks[blk + 1];
                let target = blocks[(rng(&mut s) as usize) % (blk + 1)];
                writeln!(c, " if(ctx->z) goto L{}; goto L{};", if target==blocks[0] {0} else {(rng(&mut s) as usize)%(blk+1)}, blk+1).unwrap();
                let z = b.ins().load(I32, mf, p, 68);
                let _ = target;
                b.ins().brif(z, next, &[], next, &[]);
            }
        }
        let last = blocks.len()-1;
        if per % 8 != 0 || true { if b.current_block()!=Some(blocks[last]) { b.ins().jump(blocks[last], &[]); b.switch_to_block(blocks[last]); } }
        writeln!(c, "L{last}:;}}").unwrap();
        b.ins().return_(&[]);
        b.seal_all_blocks(); b.finalize(module.target_config());
        module.define_function(id, &mut ctx).unwrap();
        module.clear_context(&mut ctx);
    }
    let obj = module.finish().emit().unwrap();
    eprintln!("cranelift {} funcs x {} instr: {:?}, obj {} bytes", funcs, per, t.elapsed(), obj.len());
    std::fs::write("/tmp/cl.o", obj).unwrap();
    std::fs::write("/tmp/syn.c", c).unwrap();
}
fn continue_v(b: &mut FunctionBuilder) -> cranelift_codegen::ir::Value { b.ins().iconst(I32, 0) }
