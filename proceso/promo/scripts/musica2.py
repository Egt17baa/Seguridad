import numpy as np, wave, sys
sr=44100; dur=float(sys.argv[2]); n=int(sr*dur); t=np.arange(n)/sr
out=np.zeros(n)
def note(f): return 440*2**((f-69)/12)
def env(L,a=.005,d=.35):
    x=np.arange(L)/sr; return np.minimum(1,x/a)*np.exp(-x/d)
bpm=110; beat=60/bpm; step=beat/2
# acordes: C, Am, F, G (2 compases cada uno ~ 3.5 s)
chords=[[60,64,67,72],[57,60,64,69],[53,57,60,65],[55,59,62,67]]
seg=dur/16
for ci,ch in enumerate(chords*4):
    s0=ci*seg
    # pad suave
    i0=int(s0*sr); i1=min(n,int((s0+seg+.4)*sr)); L=i1-i0; x=np.arange(L)/sr
    pe=np.minimum(1,x/.6)*np.minimum(1,(L/sr-x)/.6)
    for m in ch[:3]:
        f=note(m-12)
        out[i0:i1]+=0.05*pe*(np.sin(2*np.pi*f*x)+0.3*np.sin(2*np.pi*2*f*x+.3))
    # arpegio pulsado
    k=0; tt=s0
    while tt<s0+seg-1e-6:
        m=ch[[0,1,2,3,2,1,0,2][k%8]]+12
        f=note(m); i=int(tt*sr); L=int(.5*sr); L=min(L,n-i); x=np.arange(L)/sr
        out[i:i+L]+=0.09*env(L,.003,.22)*(np.sin(2*np.pi*f*x)+.4*np.sin(2*np.pi*2*f*x)+.15*np.sin(2*np.pi*3*f*x))
        k+=1; tt+=step
    # bajo
    f=note(ch[0]-24); 
    for b in range(int(seg/beat)):
        i=int((s0+b*beat)*sr); L=min(int(.45*sr),n-i); x=np.arange(L)/sr
        out[i:i+L]+=0.10*env(L,.01,.3)*np.sin(2*np.pi*f*x)
# bombo suave desde 3.5 s
tt=3.5
while tt<dur-.6:
    i=int(tt*sr); L=min(int(.3*sr),n-i); x=np.arange(L)/sr
    f=110*np.exp(-x*18)+45
    out[i:i+L]+=0.22*np.exp(-x*12)*np.sin(2*np.pi*np.cumsum(f)/sr)
    tt+=beat
# brillo final
i=int((dur-1.8)*sr); L=n-i; x=np.arange(L)/sr
for m in [72,76,79,84]:
    out[i:]+=0.04*np.exp(-x*1.2)*np.sin(2*np.pi*note(m)*x)
# fundidos y eco simple
fade=np.ones(n); fi=int(.4*sr); fo=int(1.2*sr)
fade[:fi]=np.linspace(0,1,fi); fade[-fo:]=np.linspace(1,0,fo)
d=int(.27*sr); echo=np.zeros(n); echo[d:]=out[:-d]*.28
out=(out+echo)*fade
out/=np.max(np.abs(out))*1.15
st=np.stack([out, np.roll(out,int(.012*sr))],1)
with wave.open(sys.argv[1],'wb') as w:
    w.setnchannels(2); w.setsampwidth(2); w.setframerate(sr)
    w.writeframes((st*32767).astype(np.int16).tobytes())
