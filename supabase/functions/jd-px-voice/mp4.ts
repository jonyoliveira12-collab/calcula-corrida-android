/** Strict, bounded audio-only MP4 validation. Duration is derived on the server, not trusted from clients. */
export function audioDurationMs(bytes:Uint8Array):number {
 if(bytes.length<64||bytes.length>1048576)throw Error('audio');
 const view=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength);
 const text=(at:number)=>String.fromCharCode(...bytes.subarray(at,at+4));
 let ftyp=false,audio=false,aac=false,media=false,video=false,count=0;const durations:number[]=[];
 function walk(start:number,end:number,depth:number){
  if(depth>7)throw Error('audio');
  for(let pos=start;pos<end;){
   if(++count>4000||end-pos<8)throw Error('audio');
   let size=view.getUint32(pos);let header=8;const kind=text(pos+4);
   if(size===1){if(end-pos<16)throw Error('audio');const big=view.getBigUint64(pos+8);if(big>BigInt(bytes.length))throw Error('audio');size=Number(big);header=16;}
   if(size===0)size=end-pos;
   if(size<header||pos+size>end)throw Error('audio');
   const body=pos+header,stop=pos+size;
   if(kind==='ftyp'){if(size<header+8)throw Error('audio');ftyp=true;}
   if(kind==='mdat'&&stop>body)media=true;
   if(kind==='hdlr'){if(stop<body+12)throw Error('audio');audio||=text(body+8)==='soun';video||=text(body+8)==='vide';}
   if(kind==='mvhd'||kind==='mdhd'){
    const version=bytes[body];const timeAt=body+(version===0?12:version===1?20:0);
    if(timeAt===body||stop<timeAt+(version===0?8:12))throw Error('audio');
    const scale=view.getUint32(timeAt);const ticks=version===0?view.getUint32(timeAt+4):Number(view.getBigUint64(timeAt+4));
    if(!scale||!Number.isSafeInteger(ticks)||ticks<=0)throw Error('audio');durations.push(ticks*1000/scale);
   }
   if(kind==='stsd'){
    if(stop<body+16||view.getUint32(body+4)!==1)throw Error('audio');
    aac||=text(body+12)==='mp4a';
   }
   if(['moov','trak','mdia','minf','stbl'].includes(kind))walk(body,stop,depth+1);
   pos=stop;
  }
 }
 walk(0,bytes.length,0);
 const duration=Math.ceil(Math.max(...durations));
 if(!ftyp||!audio||!aac||!media||video||!Number.isFinite(duration)||duration<250||duration>61000)throw Error('audio');
 return duration;
}
