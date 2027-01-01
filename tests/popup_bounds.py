"""Return actual native overlay bounds in the synthetic Android screenshot."""
import struct
import sys
raw = sys.stdin.buffer.read()
if len(raw)<12:
    raise SystemExit("Empty synthetic screen")
w,h,fmt=struct.unpack_from('<III',raw)
if not (0<w<=8192 and 0<h<=8192 and fmt in (1,2) and len(raw)-w*h*4 in (12,16)):
    raise SystemExit("Unexpected Android screenshot format")
p=raw[-w*h*4:]
color=bytes((23,36,31))
x0,y0,x1,y1=w,h,-1,-1
i=p.find(color)
while i>=0:
    if i%4==0:
        q=i//4
        x,y=q%w,q//w
        x0=min(x0,x);y0=min(y0,y);x1=max(x1,x);y1=max(y1,y)
    i=p.find(color,i+1)
if x1<0:
    raise SystemExit("No visible popup")
print(x0,y0,x1+1,y1+1,w,h)
