import {audioDurationMs} from './mp4.ts';
const assert=(v:boolean)=>{if(!v)throw Error('assertion failed')};
const atom=(type:string,data:Uint8Array)=>{const out=new Uint8Array(data.length+8);new DataView(out.buffer).setUint32(0,out.length);out.set(new TextEncoder().encode(type),4);out.set(data,8);return out};
const concat=(...chunks:Uint8Array[])=>{const out=new Uint8Array(chunks.reduce((n,c)=>n+c.length,0));let i=0;for(const c of chunks){out.set(c,i);i+=c.length}return out};
function fixture(duration=1000,handler='soun',codec='mp4a'){
 const time=new Uint8Array(20);const v=new DataView(time.buffer);v.setUint32(12,1000);v.setUint32(16,duration);
 const h=new Uint8Array(16);h.set(new TextEncoder().encode(handler),8);
 const stsd=new Uint8Array(16);new DataView(stsd.buffer).setUint32(4,1);stsd.set(new TextEncoder().encode(codec),12);
 return concat(atom('ftyp',new TextEncoder().encode('isom0000')),atom('moov',concat(atom('mvhd',time),atom('trak',atom('mdia',concat(atom('mdhd',time),atom('hdlr',h),atom('minf',atom('stbl',atom('stsd',stsd)))))))),atom('mdat',new Uint8Array(512)));
}
function rejects(data:Uint8Array){let failed=false;try{audioDurationMs(data)}catch{failed=true}assert(failed)}
Deno.test('duration is read from MP4 metadata, not a caller-supplied number',()=>{assert(audioDurationMs(fixture(4200))===4200)});
Deno.test('limits, missing data, oversized boxes and invalid codecs are rejected',()=>{
 for(const n of [0,100,61001,3600000])rejects(fixture(n));rejects(new Uint8Array(1048577));rejects(new Uint8Array(64));rejects(fixture(1000,'vide'));rejects(fixture(1000,'soun','avc1'));
 const corrupt=fixture();new DataView(corrupt.buffer).setUint32(0,corrupt.length+100);rejects(corrupt);
});
Deno.test('the existing real Android-compatible AAC fixture is valid',async()=>{
 const path=new URL('../../../app/src/androidTest/assets/chat-tone.m4a',import.meta.url);const bytes=await Deno.readFile(path);const duration=audioDurationMs(bytes);assert(duration>=250&&duration<=61000);
});
