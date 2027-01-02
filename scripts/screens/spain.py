import sys,math,json,time,re,urllib.request,datetime
import xml.etree.ElementTree as E
def near(p,l,cum):
    """How far [p] is from the line, and the meters along it."""
    k=math.cos(math.radians(p[1]))*111320; best=(9e9,0)
    for i in range(len(l)-1):
        ax,ay,bx,by=(l[i][0]-p[0])*k,(l[i][1]-p[1])*111320,(l[i+1][0]-p[0])*k,(l[i+1][1]-p[1])*111320
        d=(bx-ax)**2+(by-ay)**2; t=0 if d==0 else max(0,min(1,-(ax*(bx-ax)+ay*(by-ay))/d)); best=min(best,(math.hypot(ax+t*(bx-ax),ay+t*(by-ay)),cum[i]+t*math.sqrt(d)))
    return best
def spain(get, raw):
    """Works of this moment in Spain's file that lie on a motorway route, read apart from the app: (route's goal, line, meters, [(from, to, words)])."""
    L=lambda e:e.tag.split('}')[-1]; now=datetime.datetime.now(datetime.timezone.utc); recs=[]
    for r in E.fromstring(raw).iter():
        if L(r)!='situationRecord': continue
        g=lambda k,x=r:[y.text.strip() for y in x.iter() if L(y)==k and y.text and y.text.strip()]
        when=lambda k:[datetime.datetime.fromisoformat(t.replace('Z','+00:00')) for t in g(k)[:1]]
        if not set(g('roadOrCarriagewayOrLaneManagementType'))&{'laneClosures','narrowLanes','newRoadworksLayout','carriagewayClosures','singleAlternateLineTraffic'}: continue
        if any('SlipRoad' in c for c in g('carriageway')): continue   # a ramp is not on the way of who drives on
        if g('causeType')[:1]!=['roadMaintenance'] or g('vehicleType')[:1] not in ([],['anyVehicle']): continue
        if any(t>now for t in when('overallStartTime')) or any(t<now+datetime.timedelta(hours=1) for t in when('overallEndTime')): continue
        end=lambda k:next(((float(g('longitude',x)[0]),float(g('latitude',x)[0])) for x in r.iter() if L(x)==k and g('latitude',x)),None)
        if end('from') and end('to') and re.match('(A|AP|R)-',(g('roadNumber')+g('roadName')+[''])[0]): recs.append((end('from'),end('to'),' '.join((g('roadNumber')+g('roadName'))[:1]+g('roadOrCarriagewayOrLaneManagementType')[:1]+['km']+g('kilometerPoint')[:2]+g('tpegDirection')[:1])))
    far=lambda p,q:math.hypot((p[1]-q[1])*111320,(p[0]-q[0])*111320*math.cos(math.radians(p[1])))
    M,V,S,MA,AB,GR,CO,BU=(-3.7038,40.4168),(-0.3763,39.4699),(-5.9845,37.3891),(-4.4214,36.7213),(-1.8585,38.9943),(-3.5986,37.1773),(-8.4115,43.3623),(-3.6969,42.3439); CR,AL=(-3.9290,38.9848),(-2.4637,36.8340)
    for a,b in ((V,M),(M,V),(AB,CR),(CR,AB),(M,S),(S,M),(M,MA),(GR,AL),(AL,GR),(M,CO),(CO,M),(M,BU),(BU,M)):
        line=get(f"https://router.project-osrm.org/route/v1/driving/{a[0]},{a[1]};{b[0]},{b[1]}?overview=full&geometries=geojson")["routes"][0]["geometry"]["coordinates"]; cum=[0]
        for p,q in zip(line,line[1:]): cum.append(cum[-1]+far(p,q))
        on=[]
        for f,t,w in recs:
            (d1,x),(d2,y)=near(f,line,cum),near(t,line,cum)
            if d1<25 and d2<25 and 5000<x<y<cum[-1]-5000: on.append((x,y,w))   # from before to: the way the driver goes
        on.sort(); print("  route",a,b,round(cum[-1]/1000),"km, works:",[(round(x/1000,1),round(y/1000,1),w) for x,y,w in on],flush=True)
        on=[o for k,o in enumerate(on) if all(o[0]-y>4000 for _,y,_ in on[:k])]
        if on: return b,line,cum,on
    return None
if __name__=='__main__':
    get=lambda u:json.load(urllib.request.urlopen(urllib.request.Request(u,headers={"User-Agent":"NavSTR/1.0"}),timeout=40))
    r=spain(get,open(sys.argv[1],'rb').read()); print(r and (r[0],r[3]))
