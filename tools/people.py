"""Sculpts everybody in the war: one body and one head per side, ordinary people, a doctor, an official. Bodies and heads
share a skeleton and are drawn together, so they can be mixed. Two sizes of each. Usage: people.py preview.png [names...]"""
import sys, os, math, json, struct
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
import numpy as np
from sculpt import *
import sculpt as S
L=np.linspace
def skel(s):
    humanoid(s,.92,1.2,1.5,1.6,(.2,1.42,0),(.25,1.15,.02),(.26,.89,-.04),.09,(.1,.5,-.01),(.1,.08,0));return s
def around(s,bone,y,rx,rz,r,mat,n=14,a0=0,a1=2*math.pi,z=0,op=2,k=.02,dy=0):
    s.path(bone,[(rx*math.sin(a),y+dy*math.sin(a),z-rz*math.cos(a)) for a in L(a0,a1,n)],[r]*n,mat=mat,op=op,k=k)
def trunk(s,bulk=1.,arm='cloth',fore=None,hand='skin',leg='cloth',boot='dark',shirt='cloth',belt='bark',high=.3):
    b=bulk;s.path('chest',[(0,1.08,.0),(0,1.24,.005),(0,1.37,.012)],[.122*b,.133*b,.142*b],mat=shirt,k=.1,sx=1.2,sz=.8)
    s.add('body',(0,.95,.0),(0,1.08,0),.13*b,.12*b,mat=shirt,k=.08,sx=1.16,sz=.84);s.add('body',(0,.9,0),(0,.94,0),.128*b,.13*b,mat=leg,k=.06,sx=1.12,sz=.86)
    s.both('arm',(.05,1.42,.01),(.2,1.42,0),.078*b,.066*b,mat=arm,k=.08);s.both('arm',(.2,1.42,0),(.25,1.15,.02),.063*b,.052*b,mat=arm,k=.05)
    s.both('fore',(.25,1.15,.02),(.26,.91,-.036),.052*b,.041*b,mat=fore or arm,k=.04)
    s.both('hand',(.26,.885,-.04),(.262,.82,-.055),.034,.031,mat=hand,k=.03,sx=.72)
    for i in range(4): z=-.085+.021*i;s.both('hand',(.264,.815,z),(.258,.775,z-.006),.0125,.012,mat=hand,k=.012).both('hand',(.258,.775,z-.006),(.236,.762,z-.004),.012,.0095,mat=hand,k=.01)
    s.both('hand',(.25,.85,-.075),(.232,.805,-.098),.0135,.011,mat=hand,k=.015)
    s.both('leg',(.088,.92,0),(.1,.5,-.01),.087*b,.062*b,mat=leg,k=.07);s.both('shin',(.1,.5,-.01),(.1,.12,.01),.062*b,.047*b,mat=leg,k=.04)
    s.both('shin',(.1,high,.004),(.1,.09,.012),.057*b,.052*b,mat=boot,k=.02);s.both('shin',(.1,.058,.03),(.102,.05,-.13),.052,.043,mat=boot,k=.05);s.both('shin',(.1,.016,.05),(.102,.016,-.14),.05,.046,mat='claw' if boot!='skin' else 'skin',op=2,sz=1,k=.01) if boot!='skin' else None
    if belt: around(s,'body',.955,.158*b,.118*b,.017,belt);s.add('body',(-.018,.955,-.128*b),(.018,.955,-.128*b),.019,mat='claw',op=2)
    s.path('neck',[(0,1.44,.02),(0,1.6,-.002)],[.062,.052],k=.04)
def plates(s,mat='shell',y0=1.12,y1=1.36,back=True,b=1.):
    for y in L(y0,y1,4): s.add('chest',(-.085*b,y,-.098*b),(.085*b,y,-.098*b),.047,mat=mat,op=2,sz=.62)
    if back:
        for y in L(y0,y1,4): s.add('chest',(-.085*b,y,.105*b),(.085*b,y,.105*b),.047,mat=mat,op=2,sz=.6)
    for k in(1,-1): s.path('chest',[(k*.09,1.38,-.1),(k*.1,1.475,-.01),(k*.09,1.38,.11)],[.022]*3,mat='bark',op=2)
def pouches(s,xs=(-.1,-.035,.035,.1),y=1.0,mat='bark',r=.03,z=-.138):
    for x in xs: zz=z+.55*x*x*3;s.add('body',(x,y+.02,zz),(x,y-.025,zz),r,mat=mat,op=2,sz=.75);s.add('body',(x,y+.03,zz-.012),(x,y+.022,zz-.014),r*.95,mat=mat,op=2,sz=.6)
def pack(s,mat='bark',roll=None,r=.1,y=1.26):
    s.path('chest',[(0,y-.1,.185),(0,y+.08,.18)],[r,r*.92],mat=mat,op=2,sx=1.25,sz=.62);s.add('chest',(-.06,y-.08,.25),(.06,y-.08,.25),.045,mat=mat,op=2,sz=.6)
    for k in(1,-1): s.path('chest',[(k*.09,1.44,.1),(k*.105,1.475,0),(k*.1,1.36,-.115),(k*.13,1.14,-.06),(k*.12,1.1,.1)],[.013]*5,mat='claw' if mat=='bark' else 'bark',op=2)
    if roll: s.add('chest',(-.15,y+.17,.18),(.15,y+.17,.18),.052,mat=roll,op=2)
def skirt(s,y1,r0,r1,mat='cloth',n=12,open_=0,bone='body',k=.08,jag=.0,seed=0,y0=1.0,z=.0,t=.035):
    g=np.random.default_rng(seed)
    for a in L(open_,2*math.pi-open_,n):
        x,zz=math.sin(a),-math.cos(a);e=y1+jag*g.random();s.add(bone,(.128*x,y0,.1*zz+z),(r0*x*(1.03),(y0+e)/2,r0*.82*zz+z),t,t*.95,mat=mat,k=k);s.add(bone,(r0*x*1.03,(y0+e)/2,r0*.82*zz+z),(r1*x,e,r1*.86*zz+z),t*.95,t*.62,mat=mat,k=k)
def lapels(s,mat='cloth',tie=None):
    for k in(1,-1): s.path('chest',[(k*.05,1.45,-.055),(k*.052,1.35,-.128),(k*.012,1.2,-.125)],[.02,.021,.01],mat=mat,op=2,sz=.6)
    if tie: s.path('chest',[(0,1.42,-.095),(0,1.32,-.13),(0,1.17,-.118)],[.013,.017,.02],mat=tie,op=2,sz=.6)
    for y in(1.14,1.06): s.add('chest',(.012,y,-.122),(.012,y,-.124),.0085,mat='claw',op=2)
def scarf(s,mat='ember',r=.034,tail=True):
    around(s,'neck',1.5,.075,.07,r,mat,10,op=0,k=.02);around(s,'neck',1.535,.068,.062,r*.8,mat,10,op=0,k=.02)
    if tail: s.path('chest',[(.04,1.48,-.085),(.055,1.36,-.135),(.05,1.24,-.135)],[r*.8,r*.75,r*.6],mat=mat,op=2,sz=.45)
def cloak(s,mat,y1=.5,hood=False,seed=1,jag=.1,front=.9,r=.26):
    g=np.random.default_rng(seed)
    for a in L(front,2*math.pi-front,13):
        x,z=math.sin(a),-math.cos(a);e=y1+jag*g.random();s.path('chest',[(.1*x,1.47,.06*z+.02),(.215*x,1.36,.13*z+.02),(r*.9*x,1.02,.19*z+.03)],[.034,.036,.034],mat=mat,k=.06);s.add('body',(r*.9*x,1.03,.19*z+.03),(r*x,e,.22*z+.05),.034,.018,mat=mat,k=.06)
def patch(s,bone,a,b,mat='ember',r=.02): s.add(bone,a,b,r,mat=mat,op=2)
def armband(s,mat='ember',side=1,y=1.29):
    x=.225*side;s.path('arm_l' if side>0 else 'arm_r',[(x+.058*math.sin(a),y,.01-.058*math.cos(a)) for a in L(0,6.3,12)],[.017]*12,mat=mat,op=2)
# ------------------------------------------------------------------ bodies
def b_collectors(s):
    trunk(s,1.02,hand='dark',boot='dark',high=.42);skirt(s,.36,.17,.235,open_=.32,n=13);lapels(s);armband(s);around(s,'body',.97,.168,.13,.019,'bark')
    pouches(s,(-.09,.09),.98);s.path('chest',[(-.13,1.42,-.05),(0,1.24,-.14),(.13,1.03,-.09)],[.012]*3,mat='bark',op=2);pack(s,'shell',r=.085);s.add('chest',(-.05,1.2,.25),(-.05,1.38,.25),.034,mat='claw',op=2);s.add('chest',(.05,1.2,.25),(.05,1.38,.25),.034,mat='claw',op=2)
def b_forsaken(s):
    trunk(s,.92,arm='skin',fore='bone',hand='skin',leg='cloth',boot='bone',belt=None,high=.34);skirt(s,.42,.15,.22,jag=.25,seed=3,n=14);cloak(s,'cloth',.72,seed=5,jag=.3,r=.23)
    g=np.random.default_rng(2)
    for i in range(6): a=-.9+.36*i;s.path('chest',[(.07*math.sin(a),1.46,-.05-.05*math.cos(a)),(.1*math.sin(a),1.36,-.1-.045*math.cos(a))],[.006,.006],mat='bark',op=2).add('chest',(.1*math.sin(a),1.35,-.105-.045*math.cos(a)),(.105*math.sin(a),1.29,-.105-.04*math.cos(a)),.013,.006,mat='tooth',op=2)
    around(s,'body',.97,.15,.115,.014,'bark');around(s,'body',.94,.153,.118,.012,'bark')
def b_free_camps(s):
    trunk(s,1.0,boot='bark',leg='bone',high=.26);skirt(s,.8,.158,.172,y0=.98,n=12);scarf(s);pack(s,'bark','shell');pouches(s,(-.09,.09),.99)
    patch(s,'arm_l',(.268,1.24,-.02),(.27,1.2,-.02),'shell',.022);patch(s,'leg_r',(-.1,.62,-.07),(-.1,.57,-.068),'cloth',.028);patch(s,'chest',(.07,1.18,-.12),(.09,1.15,-.118),'shell',.026);lapels(s)
def b_ninth_division(s):
    trunk(s,1.05,boot='bark',high=.32);plates(s);pouches(s);pack(s,'bark','cloth');s.both('shin',(.1,.52,-.06),(.1,.46,-.058),.04,mat='shell',op=2);s.both('arm',(.215,1.43,0),(.24,1.33,0),.066,.062,mat='shell',op=2,k=.02)
    s.add('body',(.165,.9,0),(.17,.76,0),.034,.028,mat='bark',op=2,sz=1.2);s.path('chest',[(-.11,1.4,.17),(-.12,1.75,.2)],[.006,.004],mat='claw',op=2)
def b_lantern_guard(s):
    trunk(s,1.02,boot='bark',hand='bone',high=.4);skirt(s,.24,.175,.26,open_=.22,n=14);lapels(s);scarf(s);around(s,'body',.98,.168,.13,.017,'bark')
    for k in(1,-1): s.path('chest',[(k*.17,1.45,-.02),(k*.1,1.36,-.115),(k*.02,1.27,-.145)],[.014,.012,.01],mat='ember',op=2)
    s.add('body',(-.17,.98,-.07),(-.18,.93,-.08),.006,mat='claw',op=2);s.add('body',(-.185,.9,-.085),(-.185,.8,-.085),.04,.043,mat='tooth',op=2);s.add('body',(-.185,.925,-.085),(-.185,.915,-.085),.045,.05,mat='claw',op=2);s.add('body',(-.185,.785,-.085),(-.185,.775,-.085),.05,mat='claw',op=2)
    s.both('arm',(.2,1.475,0),(.225,1.47,0),.05,.045,mat='ember',op=2,k=.01)
def b_salt_republic(s):
    trunk(s,.98,leg='bone',boot='bark',high=.24);skirt(s,.46,.17,.225,n=14,jag=.04);around(s,'body',.99,.166,.128,.03,'ember');s.path('body',[(.1,.98,-.13),(.13,.8,-.17),(.12,.62,-.18)],[.028,.03,.02],mat='ember',op=2,sz=.5);scarf(s,'bone',.04)
    s.path('chest',[(.13,1.42,-.05),(0,1.22,-.145),(-.13,1.03,-.09)],[.014]*3,mat='bark',op=2)
    for i in range(6): t=i/5;s.add('chest',(.1-.2*t,1.375-.29*t,-.118-.03*math.sin(3.1*t)),(.1-.2*t,1.35-.29*t,-.124-.03*math.sin(3.1*t)),.0085,mat='claw',op=2)
    s.both('fore',(.255,1.05,0),(.26,.93,-.03),.047,.044,mat='bone',op=2,k=.01)
def b_hollow_crown(s):
    trunk(s,1.04,boot='shell',hand='claw',arm='shell',fore='shell',high=.42);s.path('chest',[(0,1.14,-.02),(0,1.35,-.012)],[.15,.162],mat='shell',op=2,sx=1.14,sz=.82);s.path('chest',[(0,1.42,-.12),(0,1.24,-.152),(0,1.1,-.135)],[.012,.016,.01],mat='shell',op=2)
    s.both('arm',(.19,1.46,0),(.24,1.4,0),.076,.07,mat='shell',op=2,k=.01).both('arm',(.215,1.4,0),(.25,1.35,0),.07,.066,mat='shell',op=2,k=.01).both('fore',(.25,1.17,.02),(.25,1.13,.02),.06,mat='claw',op=2);s.both('shin',(.1,.53,-.03),(.1,.48,-.03),.062,mat='claw',op=2);skirt(s,.66,.17,.2,mat='ember',n=12);cloak(s,'ember',.22,seed=2,jag=.12,front=1.45,r=.27)
def b_vesper_institute(s):
    trunk(s,.98,leg='shell',hand='bone',boot='dark',high=.2);skirt(s,.42,.165,.225,open_=.2,n=14);lapels(s,tie='ember');s.path('chest',[(0,1.3,-.128),(0,1.05,-.135)],[.07,.075],mat='bone',op=2,sx=1.25,sz=.3);s.path('body',[(0,1.03,-.135),(0,.6,-.175)],[.08,.1],mat='bone',op=2,sx=1.15,sz=.22)
    for k in(1,-1): s.path('chest',[(k*.075,1.32,-.125),(k*.06,1.46,-.06)],[.011]*2,mat='bone',op=2)
    around(s,'body',1.0,.16,.128,.01,'bone')
    for i in range(3): s.add('chest',(-.1+.022*i,1.27,-.15),(-.1+.022*i,1.32,-.148),.0065,mat='claw',op=2)
def b_ironmouth_union(s):
    trunk(s,1.12,boot='claw',hand='bark',fore='bark',high=.36);s.path('chest',[(0,1.34,-.135),(0,1.08,-.14)],[.075,.09],mat='bark',op=2,sx=1.35,sz=.3);s.path('body',[(0,1.05,-.14),(0,.55,-.165)],[.095,.1],mat='bark',op=2,sx=1.25,sz=.28);around(s,'body',.99,.176,.138,.02,'claw')
    for k in(1,-1): s.path('chest',[(k*.09,1.35,-.135),(k*.1,1.49,0),(k*.06,1.35,.13)],[.017]*3,mat='bark',op=2)
    s.both('arm',(.2,1.47,0),(.25,1.4,0),.074,.07,mat='shell',op=2,k=.01);s.add('chest',(-.06,1.16,.19),(-.06,1.4,.19),.055,mat='ember',op=2);s.add('chest',(.06,1.16,.19),(.06,1.4,.19),.055,mat='ember',op=2);s.path('chest',[(.06,1.44,.19),(.17,1.5,.1),(.2,1.3,-.05)],[.013]*3,mat='dark',op=2)
def b_drowned_fleet(s):
    trunk(s,1.08,boot='shell',hand='bark',high=.34);skirt(s,.7,.175,.205,n=13);s.path('chest',[(0,1.44,.0),(0,1.39,.0)],[.12,.175],mat='shell',op=2,sx=1.12,sz=.9)
    for i in range(8): a=i*math.pi/4+.3;s.add('chest',(.17*math.sin(a),1.41,-.135*math.cos(a)),(.172*math.sin(a),1.42,-.137*math.cos(a)),.014,mat='claw',op=2)
    around(s,'body',.98,.172,.136,.024,'bark');s.path('chest',[(0,1.34,-.15),(0,1.24,-.155)],[.035,.045],mat='claw',op=2,sz=.6);pack(s,'shell',r=.09)
    s.path('body',[(.17,1.0,.0),(.21,.86,-.02),(.17,.74,.02),(.2,.9,.05)],[.012]*4,mat='tooth',op=2)
def b_pale_road(s):
    trunk(s,.98,leg='bone',boot='bark',high=.36);cloak(s,'cloth',.82,seed=9,jag=.1,front=.0,r=.29);pack(s,'bark','ember',r=.1,y=1.3);s.add('body',(.19,.98,.05),(.2,.86,.05),.045,mat='shell',op=2)
    around(s,'chest',1.17,.247,.178,.012,'ember',16,op=2,z=.025)
def b_hearthless(s):
    trunk(s,1.1,fore='skin',hand='skin',leg='bone',boot='bark',high=.3);s.path('chest',[(0,1.32,-.14),(0,1.08,-.145)],[.07,.09],mat='shell',op=2,sx=1.35,sz=.3);s.path('body',[(0,1.05,-.145),(0,.48,-.17)],[.095,.11],mat='shell',op=2,sx=1.3,sz=.28);around(s,'body',.985,.178,.14,.012,'bark')
    for k in(1,-1): s.path('chest',[(k*.08,1.36,-.135),(k*.07,1.48,-.02)],[.01]*2,mat='bark',op=2)
    for i in range(5): a=1.0+.5*i;x,z=.175*math.sin(a),-.14*math.cos(a);s.path('body',[(x,.96,z),(x*1.05,.88,z*1.05),(x*1.1,.84,z*1.2-.02),(x*1.1,.87,z*1.2-.045)],[.007]*4,mat='claw',op=2)
def b_black_orchard(s):
    trunk(s,1.0,leg='shell',boot='dark',high=.42);s.path('chest',[(0,1.3,-.12),(0,1.08,-.128)],[.07,.095],mat='shell',op=2,sx=1.3,sz=.34)
    for k in(1,-1): s.path('chest',[(k*.075,1.34,-.125),(k*.1,1.475,0),(k*.05,1.3,.125)],[.016]*3,mat='shell',op=2);s.add('chest',(k*.075,1.33,-.15),(k*.075,1.33,-.152),.011,mat='claw',op=2)
    s.add('chest',(-.055,1.14,.19),(-.055,1.4,.19),.052,mat='ember',op=2);s.add('chest',(.055,1.14,.19),(.055,1.4,.19),.052,mat='ember',op=2);s.path('chest',[(0,1.44,.17),(.1,1.52,.05),(.05,1.46,-.09)],[.014]*3,mat='dark',op=2);pouches(s,(-.09,.09),.99);scarf(s,'bone',.028,False)
def b_alder_rangers(s):
    trunk(s,.98,leg='bone',boot='bark',high=.36);cloak(s,'cloth',.42,seed=11,jag=.16,front=.95,r=.25);g=np.random.default_rng(6)
    for i in range(46): a=g.uniform(1.,5.28);y=g.uniform(.6,1.42);q=.235+.05*(1.42-y);x,z=q*math.sin(a),-q*.8*math.cos(a)+.03;s.add('chest' if y>1.02 else 'body',(x,y,z),(x*1.13,y-.055,z*1.13),.017,.004,mat='ember' if i%3 else 'shell',op=2,sz=.6)
    s.path('chest',[(.13,1.42,-.05),(0,1.22,-.14),(-.13,1.03,-.09)],[.013]*3,mat='bark',op=2);pouches(s,(-.08,.08),.99);s.add('chest',(-.08,1.1,.17),(.09,1.55,.17),.035,.04,mat='bark',op=2)
    for i in range(4): s.add('chest',(.09+.014*i,1.55,.16+.01*(i%2)),(.12+.016*i,1.68,.16+.012*(i%2)),.0055,.011,mat='bone',op=2)
def b_glass_eye(s):
    trunk(s,.98,leg='shell',hand='dark',boot='dark',high=.16);skirt(s,.34,.17,.24,open_=.24,n=14);lapels(s,'cloth','ember');around(s,'body',.985,.165,.128,.016,'cloth');s.path('chest',[(0,1.43,-.09),(0,1.2,-.122)],[.035,.012],mat='bone',op=2,sz=.5);s.path('chest',[(0,1.42,-.105),(0,1.32,-.138),(0,1.2,-.132)],[.011,.015,.013],mat='ember',op=2,sz=.6)
    around(s,'chest',1.45,.1,.085,.026,'cloth',12,.35,5.93,z=.015);s.path('chest',[(.1,1.4,-.1),(.13,1.2,-.11)],[.008]*2,mat='bark',op=2);s.add('chest',(.135,1.18,-.105),(.135,1.12,-.105),.03,mat='claw',op=2)
def b_civ_a(s): trunk(s,1.0,leg='shell',boot='bark',high=.2);skirt(s,.84,.155,.165,y0=.98,n=12);lapels(s);s.path('chest',[(0,1.43,-.085),(0,1.2,-.12)],[.032,.01],mat='bone',op=2,sz=.5)
def b_civ_b(s): trunk(s,.9,leg='shell',boot='dark',high=.12);skirt(s,.34,.165,.26,n=15,mat='bone',jag=.03);around(s,'body',1.02,.142,.112,.012,'bark');scarf(s,'ember',.028);s.path('chest',[(0,1.25,-.1),(0,1.34,-.095)],[.075,.07],mat='cloth',k=.05,sx=1.4,sz=.7)
def b_civ_c(s):
    trunk(s,1.06,fore='skin',leg='shell',boot='bark',high=.26);s.path('chest',[(0,1.28,-.125),(0,1.08,-.133)],[.065,.085],mat='bark',op=2,sx=1.3,sz=.3);s.path('body',[(0,1.05,-.135),(0,.62,-.16)],[.09,.095],mat='bark',op=2,sx=1.25,sz=.26);around(s,'body',.985,.166,.13,.011,'bark')
    for k in(1,-1): s.path('chest',[(k*.08,1.31,-.125),(k*.07,1.48,-.02)],[.01]*2,mat='bark',op=2)
def b_civ_d(s): trunk(s,.92,leg='shell',boot='bark',high=.24);skirt(s,.72,.165,.19,n=13);scarf(s,'bone',.04);s.both('arm',(.2,1.44,0),(.24,1.25,.01),.076,.064,mat='cloth',k=.03);around(s,'body',.98,.158,.125,.014,'bark');s.add('body',(-.16,.94,.0),(-.17,.82,.0),.05,.055,mat='bone',op=2)
def b_doctor(s): trunk(s,.98,leg='shell',boot='dark',high=.12);skirt(s,.4,.165,.225,open_=.26,n=14);lapels(s,tie='ember');s.path('chest',[(.055,1.46,-.05),(.065,1.34,-.135),(.02,1.24,-.142),(-.05,1.33,-.135),(-.055,1.46,-.05)],[.0075]*5,mat='dark',op=2);s.add('chest',(.02,1.225,-.145),(.02,1.215,-.146),.017,mat='claw',op=2);armband(s);s.add('body',(-.18,.95,.02),(-.19,.82,.02),.06,.065,mat='bark',op=2,sx=.7)
def b_official(s): trunk(s,1.02,leg='shell',boot='dark',high=.12);skirt(s,.56,.165,.2,open_=.25,n=14);lapels(s,tie='dark');s.path('chest',[(0,1.43,-.09),(0,1.2,-.125)],[.034,.012],mat='bone',op=2,sz=.5);s.path('chest',[(.14,1.44,-.04),(.02,1.28,-.148),(-.14,1.04,-.1)],[.026]*3,mat='ember',op=2,sz=.7);[s.add('chest',(.085+.025*(i%2),1.33-.026*(i//2),-.13),(.085+.025*(i%2),1.325-.026*(i//2),-.132),.011,mat='tooth',op=2) for i in range(4)]
def b_prisoner(s):
    trunk(s,.84,arm='skin',fore='skin',boot='skin',belt=None,leg='cloth',high=.1);skirt(s,.7,.14,.17,jag=.14,seed=4,n=12);s.ribs('chest',0,1.14,1.3,5,.145,.105,r=.007,mat='cloth');around(s,'hand_l',.9,.043,.043,.012,'claw',10,z=-.04) if 0 else None
    for k,b in((1,'fore_l'),(-1,'fore_r')): s.path(b,[(k*.26+.046*math.sin(a),.92,-.035-.046*math.cos(a)) for a in L(0,6.3,12)],[.014]*12,mat='claw',op=2);s.path(b,[(k*.29,.9,-.04),(k*.31,.84,-.03),(k*.3,.78,-.04)],[.009]*3,mat='claw',op=2)
# ------------------------------------------------------------------ heads
def skull(s,f=False,seed=0,eyes=True,nose=1.,mouth=True,brow='bark',w=1.,jaw=1.,ears=True,neck=True):
    g=np.random.default_rng(seed);j=(.92 if f else 1.04)*jaw
    if neck: s.path('neck',[(0,1.47,.018),(0,1.6,.012)],[.055 if f else .061,.043 if f else .05],k=.03)
    s.path('head',[(0,1.665,-.03),(0,1.705,-.014),(0,1.755,.012)],[.071,.087,.0985],k=.06,sx=.9*w)
    for k in(1,-1): s.path('head',[(k*.064*w*j,1.668,-.0),(k*.046*w*j,1.631,-.042),(0,1.614,-.079 if f else -.083)],[.02,.022*j,.0225*j],k=.045)
    s.path('head',[(-.02,1.643,-.083),(.02,1.643,-.083)],[.021,.021],k=.035)
    if ears: 
        for k in(1,-1): s.path('head',[(k*.086*w,1.72,.0),(k*.096*w,1.69,.006),(k*.086*w,1.668,-.0)],[.014,.0145,.01],k=.012)
    n=g.uniform(-.004,.004)
    if nose: s.path('head',[(0,1.716,-.094),(0,1.684+n,-.121*nose),(0,1.672+n,-.108)],[.0085,.0115 if not f else .0095,.0095],k=.02);s.path('head',[(-.0125,1.679+n,-.108),(.0125,1.679+n,-.108)],[.0075,.0075],k=.012)
    if eyes:
        for k in(1,-1):
            x=k*(.0355+g.uniform(-.002,.002));s.add('head',(x,1.711,-.12),(x,1.711,-.115),.024,k=.02,op=1);s.add('head',(x,1.71,-.0785),(x,1.71,-.0785),.0195,mat='tooth',op=2);s.add('head',(x*.98,1.71,-.0952),(x*.98,1.71,-.0952),.0085,mat='glow',op=2)
            s.path('head',[(x-k*.019,1.7185,-.0935),(x,1.7255,-.0985),(x+k*.02,1.718,-.088)],[.0055,.0068,.005],op=2);s.path('head',[(x-k*.017,1.7,-.0935),(x,1.695,-.0965),(x+k*.018,1.701,-.088)],[.0048,.0052,.0045],op=2)
            if brow: s.path('head',[(x-k*.02,1.738+g.uniform(-.002,.003),-.1),(x+k*.004,1.742,-.1),(x+k*.024,1.735,-.088)],[.0055,.0058 if not f else .0045,.0035],mat=brow,op=2)
    if mouth: s.path('head',[(-.016,1.6365,-.1),(.016,1.6365,-.1)],[.0065]*2,k=.012);s.path('head',[(-.014,1.6505,-.101),(.014,1.6505,-.101)],[.0055]*2,k=.012)
def hair(s,style,mat='bark'):
    if style=='short': s.path('head',[(0,1.772,-.012),(0,1.765,.05),(0,1.7,.066)],[.093,.09,.068],mat=mat,k=.02,sx=.98)
    if style=='messy':
        g=np.random.default_rng(3);s.path('head',[(0,1.775,-.008),(0,1.765,.05),(0,1.69,.066)],[.096,.094,.072],mat=mat,k=.02)
        for i in range(22): a=g.uniform(0,6.28);b=g.uniform(.1,1.35);d=np.array((math.sin(b)*math.sin(a),math.cos(b),math.sin(b)*math.cos(a)));c=np.array((0,1.77,.02))+d*.085;s.add('head',c,c+d*.04+np.array((0,-.012,-.012)),.014,.004,mat=mat,k=.012)
    if style=='long':
        s.path('head',[(0,1.775,-.006),(0,1.765,.05),(0,1.68,.068)],[.0965,.096,.08],mat=mat,k=.02)
        for a in L(1.25,5.03,11): x,z=math.sin(a),-math.cos(a);s.path('head',[(.075*x,1.77,.015+.075*z),(.105*x,1.66,.02+.1*z),(.1*x,1.5,.03+.095*z)],[.03,.03,.012],mat=mat,k=.02)
    if style=='bun': s.path('head',[(0,1.772,-.008),(0,1.765,.05),(0,1.71,.062)],[.094,.09,.07],mat=mat,k=.02);s.add('head',(0,1.8,.105),(0,1.8,.115),.044,mat=mat,k=.015)
    if style=='bald': s.path('head',[(-.09,1.71,.03),(0,1.69,.092),(.09,1.71,.03)],[.02,.03,.02],mat=mat,k=.015)
    if style=='bob':
        s.path('head',[(0,1.775,-.006),(0,1.765,.045),(0,1.7,.06)],[.0965,.096,.085],mat=mat,k=.02)
        for a in L(1.05,5.23,11): x,z=math.sin(a),-math.cos(a);s.path('head',[(.08*x,1.765,.012+.078*z),(.108*x,1.63,.015+.1*z)],[.032,.02],mat=mat,k=.02)
        s.path('head',[(-.06,1.775,-.085),(0,1.785,-.095),(.06,1.775,-.085)],[.022]*3,mat=mat,k=.02)
def beard(s,mat='bark',big=False):
    s.path('head',[(-.076,1.67,-.02),(-.05,1.618,-.075),(0,1.6,-.094),(.05,1.618,-.075),(.076,1.67,-.02)],[.016,.024,.028,.024,.016],mat=mat,k=.012)
    if big: s.path('head',[(0,1.59,-.09),(0,1.52,-.09)],[.045,.018],mat=mat,k=.03)
    s.path('head',[(-.03,1.655,-.098),(0,1.662,-.112),(.03,1.655,-.098)],[.007,.008,.007],mat=mat,op=2)
def dome(s,r=.122,y=1.765,mat='shell',brim=0,drop=.0,z=.006):
    s.path('head',[(0,y,z),(0,y+.022,z)],[r,r*.97],mat=mat,op=2,sx=.94,sz=1.03)
    if brim: around(s,'head',y-drop,r*.94+brim*.4,r*1.03+brim*.5,.0095,mat,18,z=z)
def cutface(s,y=1.665,r=.085): s.add('head',(0,y,-.13),(0,y-.04,-.13),r,mat='dark',op=1,k=.004)
def h_collectors(s):
    s.path('neck',[(0,1.46,.018),(0,1.6,0)],[.07,.066],mat='cloth',k=.04);s.path('head',[(0,1.625,-.03),(0,1.7,-.01),(0,1.752,.012)],[.075,.1,.104],mat='dark',k=.08,sx=.93);dome(s,.119,1.768,brim=.03,drop=.006)
    for k in(1,-1): s.add('head',(k*.042,1.703,-.085),(k*.046,1.703,-.112),.032,.034,mat='claw',op=2);s.add('head',(k*.0465,1.703,-.12),(k*.047,1.703,-.1265),.0245,mat='glow',op=2)
    s.path('head',[(0,1.645,-.085),(0,1.632,-.138)],[.04,.036],mat='claw',op=2);s.add('head',(0,1.63,-.145),(0,1.63,-.1525),.027,mat='dark',op=2);s.path('head',[(0,1.61,-.125),(.05,1.53,-.12),(.08,1.45,-.1)],[.018]*3,mat='dark',op=2);s.add('head',(-.05,1.625,-.09),(-.075,1.615,-.105),.026,mat='claw',op=2)
def h_forsaken(s):
    skull(s,seed=1,eyes=False,nose=.95,mouth=False,brow=None,ears=False);s.path('head',[(0,1.63,-.036),(0,1.7,-.016),(0,1.755,.01)],[.074,.0975,.103],mat='cloth',k=.05,sx=.94)
    for k in(1,-1): s.add('head',(k*.038,1.706,-.13),(k*.036,1.704,-.092),.021,.019,mat='dark',op=1,k=.012)
    s.path('head',[(-.045,1.645,-.092),(0,1.638,-.112),(.045,1.645,-.092)],[.0062]*3,mat='gum',op=1,k=.008)
    for i in range(7): x=-.042+.014*i;z=-.1-.011*math.cos(x*30);s.add('head',(x,1.655,z),(x+.003,1.628,z),.0035,mat='dark',op=2)
    s.path('head',[(.0,1.8,-.09),(-.012,1.76,-.107)],[.0035]*2,mat='dark',op=2);s.path('head',[(0,1.79,.03),(0,1.7,.08),(0,1.53,.07)],[.115,.115,.1],mat='shell',k=.05,sx=1.05)
    s.path('head',[(-.105,1.6,-.045),(-.115,1.72,-.06),(0,1.858,-.07),(.115,1.72,-.06),(.105,1.6,-.045)],[.024]*5,mat='shell',k=.05);around(s,'neck',1.54,.08,.075,.024,'shell',10,op=0,k=.03)
def h_free_camps(s):
    skull(s,seed=2);beard(s);s.path('head',[(0,1.77,.0),(0,1.79,.022)],[.106,.1],mat='shell',op=2,sx=.95);around(s,'head',1.758,.096,.103,.019,'ember',16,z=.008)
def h_ninth_division(s):
    skull(s,seed=3,jaw=1.05);dome(s,.119,1.782,brim=.018,drop=.022);s.path('head',[(-.093,1.72,-.0),(-.066,1.628,-.045),(0,1.588,-.07),(.066,1.628,-.045),(.093,1.72,0)],[.0065]*5,mat='bark',op=2)
    for k in(1,-1): s.add('head',(k*.04,1.812,-.108),(k*.042,1.812,-.118),.029,mat='claw',op=2);s.add('head',(k*.042,1.812,-.125),(k*.042,1.812,-.13),.022,mat='glow',op=2)
    around(s,'head',1.808,.112,.123,.0085,'dark',16,z=.006)
def h_lantern_guard(s):
    skull(s,seed=4);beard(s,big=False);s.path('head',[(0,1.778,.006),(0,1.85,.006)],[.098,.08],mat='shell',op=2)
    for r in(.1,.122,.144,.166): around(s,'head',1.775-.0*r,r,r,.0125,'shell',20,z=.006)
    around(s,'head',1.792,.097,.097,.013,'ember',16,z=.006);s.add('head',(0,1.82,-.09),(0,1.82,-.094),.02,mat='tooth',op=2)
def h_salt_republic(s):
    skull(s,seed=5,mouth=False);s.path('head',[(0,1.645,-.052),(0,1.61,-.045),(0,1.53,-.02)],[.075,.078,.08],mat='bone',k=.03,sx=1.02)
    for i,(y,r) in enumerate(((1.765,.03),(1.79,.031),(1.815,.03))): around(s,'head',y,.092-.012*i,.1-.012*i,r,'bone' if i%2 else 'cloth',14,z=.012,op=0,k=.02,dy=.018*(1 if i%2 else -1))
    s.path('head',[(0,1.81,.01),(0,1.8,.03)],[.08]*2,mat='cloth',k=.02);s.path('head',[(0,1.75,.09),(.03,1.6,.12),(.02,1.42,.13)],[.05,.045,.02],mat='cloth',k=.03);s.add('head',(0,1.795,-.115),(0,1.795,-.12),.015,mat='ember',op=2)
def h_hollow_crown(s):
    s.path('neck',[(0,1.46,.018),(0,1.6,0)],[.07,.07],mat='claw',k=.04);s.path('head',[(0,1.62,-.022),(0,1.7,-.008),(0,1.77,.008)],[.088,.111,.108],mat='shell',k=.06,sx=.92);s.path('head',[(0,1.79,-.112),(0,1.7,-.142),(0,1.6,-.112)],[.01,.014,.012],mat='shell',k=.02)
    s.path('head',[(-.082,1.716,-.075),(-.03,1.712,-.13),(-.012,1.712,-.14)],[.0085]*3,mat='dark',op=1,k=.004);s.path('head',[(.082,1.716,-.075),(.03,1.712,-.13),(.012,1.712,-.14)],[.0085]*3,mat='dark',op=1,k=.004)
    for k in(1,-1):
        for i in range(4): s.add('head',(k*(.025+.013*i),1.665-.012*(i%2),-.135),(k*(.025+.013*i),1.63-.01*(i%2),-.13),.0042,mat='dark',op=1,k=.003)
    around(s,'head',1.79,.1,.11,.012,'claw',18,z=.005)
    for i in range(9): a=2*math.pi*i/9;x,z=.101*math.sin(a),.005-.111*math.cos(a);s.add('head',(x,1.79,z),(x*1.1,1.86-.015*(i%2)*2,z*1.1),.0115,.003,mat='claw',op=2)
def h_vesper_institute(s):
    skull(s,seed=6,mouth=False,nose=.94);s.path('head',[(-.074,1.665,-.03),(-.04,1.648,-.088),(0,1.646,-.108),(.04,1.648,-.088),(.074,1.665,-.03)],[.022,.034,.036,.034,.022],mat='bone',k=.015);s.path('head',[(0,1.775,.004),(0,1.79,.03),(0,1.74,.07)],[.103,.1,.075],mat='bone',op=2,sx=.97)
    for k in(1,-1): s.add('head',(k*.037,1.71,-.1),(k*.039,1.71,-.115),.0285,mat='claw',op=2);s.add('head',(k*.039,1.71,-.12),(k*.039,1.71,-.1255),.0225,mat='ember',op=2)
    s.add('head',(0,1.712,-.114),(0,1.712,-.116),.012,mat='claw',op=2);around(s,'head',1.713,.091,.1,.0065,'dark',16,z=.0);s.add('head',(0,1.8,-.108),(0,1.8,-.116),.026,mat='claw',op=2);s.add('head',(0,1.8,-.12),(0,1.8,-.1275),.019,mat='tooth',op=2)
def h_ironmouth_union(s):
    skull(s,seed=7,mouth=False,jaw=1.1);s.path('head',[(-.082,1.66,-.03),(-.05,1.636,-.088),(0,1.63,-.112),(.05,1.636,-.088),(.082,1.66,-.03)],[.026,.036,.04,.036,.026],mat='claw',op=2)
    for i in range(6): x=-.045+.018*i;s.add('head',(x,1.654,-.135+abs(x)*.5),(x,1.612,-.135+abs(x)*.5),.0052,mat='dark',op=2)
    for k in(1,-1): s.add('head',(k*.075,1.63,-.075),(k*.105,1.62,-.09),.026,.024,mat='claw',op=2)
    dome(s,.116,1.785,'ember',brim=.03,drop=.02);s.path('head',[(0,1.87,-.09),(0,1.892,0),(0,1.87,.1)],[.012]*3,mat='ember',op=2);s.add('head',(0,1.815,-.105),(0,1.815,-.135),.03,.034,mat='claw',op=2);s.add('head',(0,1.815,-.14),(0,1.815,-.1465),.027,mat='tooth',op=2)
def h_drowned_fleet(s):
    s.path('neck',[(0,1.44,.01),(0,1.6,0)],[.1,.1],mat='shell',k=.04);s.path('head',[(0,1.69,0),(0,1.72,0)],[.148,.146],mat='shell',k=.05);around(s,'head',1.565,.115,.115,.017,'claw',18)
    s.path('head',[(.066*math.sin(a),1.7+.066*math.cos(a),-.135) for a in L(0,6.3,18)],[.0125]*18,mat='claw',op=2);s.add('head',(0,1.7,-.125),(0,1.7,-.1312),.06,mat='glow',op=2)
    for x in(-.03,0,.03): s.add('head',(x,1.755,-.142),(x,1.645,-.142),.0052,mat='claw',op=2)
    for y in(1.68,1.72): s.add('head',(-.055,y,-.142),(.055,y,-.142),.0052,mat='claw',op=2)
    for k in(1,-1): s.path('head',[(k*.142+.0*a,1.7+.04*math.cos(a),.04*math.sin(a)) for a in L(0,6.3,12)],[.01]*12,mat='claw',op=2);s.add('head',(k*.13,1.7,0),(k*.141,1.7,0),.035,mat='glow',op=2)
    s.add('head',(0,1.86,.0),(0,1.885,0),.034,.026,mat='claw',op=2);s.path('head',[(.05,1.8,.12),(.1,1.72,.2),(.08,1.5,.2)],[.017]*3,mat='dark',op=2)
def h_pale_road(s):
    skull(s,seed=8,mouth=False);hair(s,'short');s.path('head',[(-.075,1.66,-.03),(-.045,1.64,-.09),(0,1.63,-.112),(.045,1.64,-.09),(.075,1.66,-.03)],[.028,.036,.038,.036,.028],mat='ember',k=.015);s.path('head',[(0,1.61,-.1),(0,1.53,-.085)],[.05,.01],mat='ember',k=.02);around(s,'neck',1.55,.072,.07,.022,'ember',10,op=0,k=.02)
    s.path('head',[(0,1.785,.006),(0,1.855,.006)],[.097,.072],mat='shell',op=2,sx=.95);s.path('head',[(0,1.905,-.04),(0,1.9,.05)],[.018]*2,mat='shell',op=1,k=.03)
    for r in(.102,.125,.148,.17): around(s,'head',1.782+.35*max(0,r-.13),r,r*1.03,.0125,'shell',20,z=.006,dy=0)
    around(s,'head',1.8,.096,.098,.01,'bark',16,z=.006)
def h_hearthless(s):
    s.path('neck',[(0,1.46,.018),(0,1.6,0)],[.074,.066],k=.04);s.path('head',[(0,1.62,-.036),(0,1.7,-.012),(0,1.76,.012)],[.08,.103,.107],mat='bone',k=.08,sx=.95)
    for k in(1,-1): s.add('head',(k*.038,1.708,-.135),(k*.036,1.706,-.09),.019,.016,mat='dark',op=1,k=.008);s.add('head',(k*.036,1.706,-.0865),(k*.036,1.706,-.0865),.0125,mat='tooth',op=2);s.add('head',(k*.036,1.706,-.097),(k*.036,1.706,-.097),.0055,mat='glow',op=2)
    s.path('head',[(-.04,1.635,-.098),(0,1.628,-.115),(.04,1.635,-.098)],[.013,.017,.013],mat='gum',op=1,k=.01)
    for i in range(8): x=-.036+.0103*i;s.add('head',(x,1.645,-.106+.4*abs(x)*.5),(x,1.632,-.108+.4*abs(x)*.5),.0052,.004,mat='tooth',op=2)
    for i in range(6): y=1.665+.026*i;s.add('head',(-.014,y,-.121+.7*max(0,y-1.72)*.35),(.014,y+.006,-.121+.7*max(0,y-1.72)*.35),.0035,mat='dark',op=2)
    s.path('head',[(0,1.665,-.115),(.0,1.8,-.095)],[.0035]*2,mat='dark',op=1,k=.004);around(s,'neck',1.545,.072,.07,.018,'bark',12);s.path('head',[(-.07,1.8,.03),(-.09,1.87,.03)],[.03,.008],mat='bone',k=.03);s.path('head',[(.07,1.8,.03),(.1,1.85,.03)],[.03,.008],mat='bone',k=.03)
def h_black_orchard(s):
    s.path('neck',[(0,1.46,.018),(0,1.6,0)],[.068,.062],mat='bark',k=.04);s.path('head',[(0,1.625,-.03),(0,1.7,-.01),(0,1.755,.012)],[.075,.1,.104],mat='bark',k=.08,sx=.93);s.path('head',[(0,1.67,-.09),(0,1.63,-.17),(0,1.55,-.24)],[.05,.036,.01],mat='bark',k=.04)
    for k in(1,-1): s.add('head',(k*.044,1.712,-.085),(k*.05,1.712,-.108),.028,.03,mat='claw',op=2);s.add('head',(k*.05,1.712,-.115),(k*.051,1.712,-.12),.0225,mat='glow',op=2);[s.add('head',(k*.02,1.652-.02*i,-.15-.02*i),(k*.034,1.652-.02*i,-.145-.02*i),.0045,mat='dark',op=2) for i in range(3)]
    s.path('head',[(0,1.79,.006),(0,1.835,.006)],[.098,.08],mat='shell',op=2)
    for i,r in enumerate((.1,.122,.145,.168,.19)): around(s,'head',1.79-.008*i,r,r,.0125,'shell',22,z=.006)
    around(s,'head',1.805,.097,.098,.012,'ember',16,z=.006)
def h_alder_rangers(s):
    skull(s,seed=9,eyes=False,mouth=False,brow=None,nose=0);s.path('head',[(0,1.63,-.045),(0,1.7,-.024),(0,1.75,-.008)],[.066,.0925,.095],mat='bone',k=.05,sx=.92);s.path('head',[(0,1.77,-.1),(0,1.7,-.128),(0,1.64,-.118)],[.012,.02,.012],mat='bone',k=.03)
    for k in(1,-1):
        s.path('head',[(k*.02,1.708,-.13),(k*.06,1.716,-.1)],[.0095,.008],mat='dark',op=1,k=.006);s.path('head',[(k*.03,1.8,-.075),(k*.07,1.88,-.075),(k*.06,1.96,-.05)],[.014,.011,.004],mat='tooth',op=2);s.path('head',[(k*.07,1.88,-.075),(k*.125,1.93,-.08)],[.0095,.003],mat='tooth',op=2);s.path('head',[(k*.052,1.845,-.075),(k*.1,1.86,-.1)],[.009,.003],mat='tooth',op=2)
    for i in range(5): s.path('head',[(-.05+.025*i,1.77,-.107),(-.045+.0225*i,1.62,-.107)],[.0032]*2,mat='dark',op=1,k=.004)
    s.path('head',[(0,1.79,.03),(0,1.7,.08),(0,1.53,.07)],[.113,.113,.1],mat='cloth',k=.05,sx=1.05);s.path('head',[(-.105,1.58,-.04),(-.114,1.72,-.052),(0,1.852,-.058),(.114,1.72,-.052),(.105,1.58,-.04)],[.022]*5,mat='cloth',k=.05);around(s,'neck',1.53,.085,.08,.026,'cloth',10,op=0,k=.03)
    g=np.random.default_rng(8)
    for i in range(18): a=g.uniform(-1.6,1.6);y=g.uniform(1.62,1.88);q=.118;s.add('head',(q*math.sin(a),y,.05+.075*math.cos(a)),(q*1.2*math.sin(a),y-.045,.05+.1*math.cos(a)),.014,.003,mat='ember' if i%3 else 'shell',op=2,sz=.6)
def h_glass_eye(s):
    skull(s,seed=10,jaw=.97);hair(s,'short');s.path('head',[(0,1.792,.006),(0,1.845,.008)],[.0965,.078],mat='shell',op=2,sx=.93,sz=1.05);s.path('head',[(0,1.9,-.05),(0,1.895,.05)],[.02]*2,mat='shell',op=1,k=.03)
    for r in(.1,.12,.14): around(s,'head',1.788-.12*max(0,r-.11),r*.95,r*1.08,.012,'shell',20,z=.004)
    around(s,'head',1.803,.092,.103,.011,'dark',16,z=.006);s.add('head',(.037,1.71,-.098),(.038,1.71,-.112),.026,mat='claw',op=2);s.add('head',(.038,1.71,-.116),(.038,1.71,-.1215),.021,mat='ember',op=2);s.path('head',[(.06,1.71,-.105),(.095,1.72,.0)],[.004]*2,mat='claw',op=2)
def face(f,sd,h,b=None,**kw):
    def go(s): skull(s,f,sd,**kw);hair(s,h);beard(s,big=b=='big') if b else None
    return go
def h_officer(s):
    skull(s,seed=12,jaw=1.02);hair(s,'short');s.path('head',[(0,1.79,.004),(0,1.812,.004)],[.099,.099],mat='ember',op=2,sx=.95);s.path('head',[(0,1.845,-.012),(0,1.85,.012)],[.118,.118],mat='cloth',op=2,sx=1.0);s.path('head',[(-.07,1.79,-.072),(0,1.782,-.125),(.07,1.79,-.072)],[.017,.02,.017],mat='dark',op=2);s.add('head',(0,1.822,-.105),(0,1.822,-.112),.019,mat='tooth',op=2)
def h_wrong(s): # somebody who learned faces from a distance
    skull(s,False,21,eyes=False,mouth=False,brow=None);hair(s,'short')
    for k in(1,-1): s.add('head',(k*.036,1.711,-.13),(k*.034,1.711,-.092),.0235,.021,mat='dark',op=1,k=.02);s.add('head',(k*.035,1.711,-.09),(k*.035,1.711,-.09),.016,mat='glow',op=2)
    s.path('head',[(-.056,1.664,-.078),(-.03,1.64,-.1),(0,1.633,-.108),(.03,1.64,-.1),(.056,1.664,-.078)],[.007,.0095,.011,.0095,.007],mat='gum',op=1,k=.008)
    for i in range(15): x=-.049+.007*i;s.add('head',(x,1.655+.4*x*x*10-.004,-.104+x*x*8),(x,1.642+.4*x*x*10-.004,-.105+x*x*8),.0036,.003,mat='tooth',op=2)
def h_sack(s):
    s.path('neck',[(0,1.46,.018),(0,1.6,0)],[.06,.055],k=.04);s.path('head',[(0,1.6,-.02),(0,1.7,-.01),(0,1.77,.012)],[.088,.108,.1],mat='bone',k=.08);around(s,'neck',1.545,.074,.07,.011,'bark',12);s.path('head',[(0,1.545,-.07),(.02,1.45,-.1)],[.008]*2,mat='bark',op=2)
    for i in range(9): a=i*.7;s.add('head',(.07*math.sin(a),1.56,.0-.07*math.cos(a)),(.09*math.sin(a),1.5,-.09*math.cos(a)),.018,.008,mat='bone',k=.015)
C=dict # colors: skin cloth shell(armor/helmet) bark(leather) bone(second cloth) ember(accent) claw(metal)
W=(188,150,126);T=(162,120,94);D=(104,72,54);P_=(178,166,152)
PAL=dict(
 collectors=C(skin=P_,cloth=(74,76,78),shell=(52,54,58),bark=(40,34,30),ember=(150,26,26),claw=(58,60,62)),
 forsaken=C(skin=(170,160,146),cloth=(92,78,66),shell=(46,38,42),bark=(58,42,30),bone=(142,130,108),tooth=(196,184,150),gum=(60,14,16)),
 free_camps=C(skin=W,cloth=(98,84,58),shell=(78,96,62),bark=(84,58,36),bone=(66,70,82),ember=(82,128,62)),
 ninth_division=C(skin=T,cloth=(88,90,60),shell=(70,74,50),bark=(78,64,42),bone=(56,58,36),ember=(180,160,70),camo=(52,54,34)),
 lantern_guard=C(skin=W,cloth=(196,186,162),shell=(70,60,48),bark=(92,64,40),bone=(120,96,70),ember=(214,168,52),tooth=(255,226,140)),
 salt_republic=C(skin=T,cloth=(206,186,150),shell=(120,100,72),bark=(98,66,42),bone=(232,222,200),ember=(38,148,140)),
 hollow_crown=C(skin=W,cloth=(60,48,52),shell=(112,114,120),bark=(56,40,34),bone=(70,60,60),ember=(118,22,48),claw=(150,128,72)),
 vesper_institute=C(skin=W,cloth=(222,226,228),shell=(120,132,142),bark=(70,70,74),bone=(172,196,200),ember=(96,160,186),claw=(140,146,150)),
 ironmouth_union=C(skin=T,cloth=(76,70,66),shell=(96,66,40),bark=(66,46,32),bone=(80,76,70),ember=(196,104,34),claw=(98,92,86),tooth=(255,236,170)),
 drowned_fleet=C(skin=P_,cloth=(34,48,72),shell=(142,104,56),bark=(66,50,38),bone=(80,90,96),ember=(48,100,150),claw=(112,84,50),tooth=(170,150,110)),
 pale_road=C(skin=T,cloth=(176,152,112),shell=(112,86,58),bark=(82,58,38),bone=(104,92,76),ember=(150,72,46)),
 hearthless=C(skin=(176,136,114),cloth=(76,58,48),shell=(150,130,104),bark=(54,36,26),bone=(158,116,92),ember=(120,30,24),gum=(70,10,12)),
 black_orchard=C(skin=T,cloth=(110,96,74),shell=(62,74,86),bark=(74,58,40),bone=(150,136,96),ember=(80,140,48),shell2=0),
 alder_rangers=C(skin=T,cloth=(58,76,52),shell=(92,70,40),bark=(70,52,34),bone=(122,102,74),ember=(86,108,48),tooth=(200,186,156)),
 glass_eye=C(skin=P_,cloth=(96,100,108),shell=(62,66,74),bark=(60,46,38),bone=(214,214,210),ember=(150,190,206),claw=(120,122,126)),
 civ_a=C(cloth=(86,72,60),shell=(58,60,72),bone=(196,186,166),bark=(74,52,36)),civ_b=C(cloth=(120,64,62),bone=(80,86,104),shell=(50,44,44),ember=(182,152,96),bark=(66,48,36)),
 civ_c=C(skin=T,cloth=(104,112,118),shell=(66,60,52),bark=(108,74,44)),civ_d=C(cloth=(82,98,84),shell=(60,54,56),bone=(150,126,92),bark=(74,54,38)),
 doctor=C(cloth=(216,216,208),shell=(74,80,92),bark=(92,60,38),ember=(176,34,34)),official=C(cloth=(46,46,56),shell=(40,40,50),bone=(218,212,198),ember=(150,120,48),tooth=(214,184,92)),prisoner=C(skin=(176,150,132),cloth=(120,112,96),claw=(70,68,66)))
HC=dict(black=(26,22,20),brown=(66,44,30),blond=(166,132,82),grey=(136,132,126),red=(124,60,32))
def hp(sk,h,**k): return dict(skin=sk,bark=HC[h],**k)
HEADS={**{n:(globals()['h_'+n],PAL[n]) for n in list(PAL)[:15]},
 'm0':(face(False,31,'short'),hp(W,'brown')),'m1':(face(False,32,'messy','small'),hp(T,'black')),'m2':(face(False,33,'bald','big',jaw=1.06),hp(W,'grey')),'m3':(face(False,34,'short','small',w=1.04),hp(D,'black')),
 'f0':(face(True,41,'long'),hp(W,'brown')),'f1':(face(True,42,'bun'),hp(D,'black')),'f2':(face(True,43,'bob'),hp(W,'red')),'f3':(face(True,44,'long'),hp(T,'black')),
 'officer':(h_officer,hp(W,'black',cloth=(72,72,66),ember=(120,30,30),tooth=(214,184,92))),'wrong':(h_wrong,hp((196,170,150),'brown',gum=(40,8,10))),'sack':(h_sack,C(skin=(176,150,132),bone=(138,120,88),bark=(80,62,40)))}
BLOODY=('forsaken','hearthless','prisoner')
def tone(name,head,pal,X,M,G,AO,hi):
    c=np.array([pal[k] for k in MATS],float)[M];big,mid,fine=fbm(X,3.2,4),fbm(X,14,4),fbm(X,70,2);is_=lambda *k:np.isin(M,[MI[q] for q in k])[:,None]
    cl=is_('cloth','bone','shell','ember','bark')&~is_('claw')
    if 'camo' in pal: q=fbm(X+7,7.5,3);c=np.where((is_('cloth')|(is_('shell') if head else False))&(q>.12)[:,None],np.array(pal['camo'],float),c);c=np.where(is_('cloth')&(q<-.38)[:,None],np.array((112,102,70.)),c)
    weave=1+.055*np.sin(X[:,1]*620)*np.sin((X[:,0]+X[:,2])*620)
    f=1+.13*big+.13*mid+.09*fine;f=np.where(cl[:,0],f*weave,f);f=np.where(is_('skin')[:,0],1+.06*big+.07*mid+.04*fine,f);f=np.where(is_('tooth','glow')[:,0],1,f);c=c*f[:,None]
    if name in('hollow_crown','ninth_division','drowned_fleet','ironmouth_union') : # worn metal: bright scratches, rust in the folds
        m=is_('shell','claw') if name!='ninth_division' else is_('claw');sc=(np.abs(fbm(X*np.array([1,.3,1])+3,46,2))<.02)[:,None];c=np.where(m&sc,c*1.35,c);ru=np.clip(fbm(X+15,8,4)*2-.35,0,1)[:,None];c=np.where(m,c*(1-ru*.6)+ru*.6*np.array((104,58,32)),c)
    if head: # cheeks, lips, stubble, tired eyes
        y,z,x=X[:,1],X[:,2],np.abs(X[:,0]);sk=is_('skin')
        lip=np.exp(-((y-1.6435)/.0095)**2-(x/.024)**2-((z+.105)/.022)**2)[:,None];c=np.where(sk,c*(1-lip*np.array([.16,.42,.38])),c)
        cut=(np.abs(y-1.6438-.3*x*x*8)<.0022)&(x<.0265)&(z<-.075);c=np.where(sk&cut[:,None],np.array((46,16,16.)),c)
        if name in('m0','m1','m3','free_camps','ninth_division','glass_eye','officer','lantern_guard'): st=np.clip(1-(y-1.6)/.075,0,1)*np.clip(-z/.03,0,1)*(.5+.5*fine);c=np.where(sk,c*(1-.3*st[:,None]*np.array([1,.95,.85])),c)
        ck=np.exp(-((y-1.672)/.022)**2-((x-.05)/.02)**2)[:,None];c=np.where(sk,c*(1-ck*np.array([.0,.13,.12])),c)
        ring=np.exp(-((y-1.702)/.016)**2-((x-.036)/.02)**2-((z+.09)/.03)**2)[:,None];c=np.where(sk,c*(1-ring*np.array([.08,.14,.1])),c)
    dirt=np.clip(fbm(X+11,5,4)*1.6-.12,0,1)[:,None]*(.62 if hi!='official' else .1);dirt=np.where(is_('skin'),dirt*.55,dirt);c=np.where(is_('glow','tooth','gum'),c,c*(1-dirt*.55)+dirt*.55*np.array((62,48,34)))
    if not head: mud=np.clip(1-X[:,1:2]/.42,0,1)*np.clip(fbm(X+2,9,3)[:,None]+.75,0,1);c=c*(1-.7*mud)+.7*mud*np.array((66,50,36))
    if name in BLOODY: b=np.clip(fbm(X*np.array([1,.55,1])+21,6,4)*2.6-.55,0,1)[:,None];c=np.where(is_('glow'),c,c*(1-b*.8)+b*.8*np.array((84,8,10)))
    lamb=.74+.26*np.clip(G@np.array([.2,.88,-.42]),-.4,1);c*=((AO**.8*.5+.5) if head else (AO*.82+.18))[:,None]*(lamb*1.1)[:,None]
    gm=is_('glow')[:,0];c[gm]=np.array((10,9,10.))+np.clip(G[gm]@np.array([.3,.8,-.52])-.86,0,1)[:,None]*900
    return c
def finish(name,head,s,P,V,F,tris,tex,pal,out):
    import trimesh
    V,F=fast_simplification.simplify(V.astype(np.float32),F.astype(np.int32),target_count=tris,agg=7 if tex>200 else 10);m=trimesh.Trimesh(V,F,process=True)
    if m.volume<0: m.invert()
    at=xatlas.Atlas();at.add_mesh(m.vertices.astype(np.float32),m.faces.astype(np.uint32));po=xatlas.PackOptions();po.resolution=tex;po.padding=1 if tex<200 else 2;co=xatlas.ChartOptions();co.max_cost=8;at.generate(co,po);vm,F,UV=at[0];V=np.asarray(m.vertices)[vm];N=np.asarray(m.vertex_normals)[vm]
    pos=np.zeros((tex,tex,3));nor=np.zeros((tex,tex,3));own=np.zeros((tex,tex),bool);raster_uv(UV*tex,F.astype(np.int64),V,N,pos,nor,own);X=pos[own]
    M,G,AO=probe(X,nor[own]/np.linalg.norm(nor[own],axis=1,keepdims=True).clip(1e-9),P,s.D,.003,.022);c=tone(name,head,pal,X,M,G,AO,name)
    t=np.zeros((tex,tex,4));t[own]=np.c_[c.clip(0,255),np.full(len(c),255)];t=bleed(t,own,pal).clip(0,255).astype(np.uint8)
    B={q[0]:i for i,q in enumerate(s.bones)};w=weights(V,P,np.array([B[q] for q in s.b]),len(B),s);k=1.0
    m=dict(V=V,N=N,UV=UV,F=F,W=w,bones=[(n,-1 if p is None else B[p],tuple(np.array(v))) for n,p,v in s.bones],tex=t,glow=np.zeros((tex,tex,4),np.uint8))
    o,ww=w;q=np.floor(ww*255).astype(int);q[:,0]+=255-q.sum(1);os.makedirs(A+'meshes/people',exist_ok=True);os.makedirs(A+'textures/entity/people',exist_ok=True)
    with open(A+f'meshes/people/{out}.bin','wb') as f:
        f.write(struct.pack('>iii',len(m['bones']),len(V),len(F)))
        for n,p,v in m['bones']: e=n.encode();f.write(struct.pack('>H',len(e))+e+struct.pack('>ifff',p,*v))
        f.write(np.concatenate([V,N,UV],1).astype('>f4').tobytes());f.write(o.tobytes());f.write(q.astype(np.uint8).tobytes());f.write(F.astype('>i4').tobytes());f.write(bytes(len(F)))
    Image.fromarray(t).convert('RGB').save(A+f'textures/entity/people/{out}.png');json.dump({"texture":{"blur":tex>200}},open(A+f'textures/entity/people/{out}.png.mcmeta','w'))
    return m
def make(name,head):
    s=skel(Body((.0045,9,.008,16,.6) if not head else (.0012,20,.0015,30,.6)))
    if head: fn,pal=HEADS[name];fn(s)
    else: fn,pal=globals()['b_'+name],PAL[name];fn(s)
    pal={**BASE,'tooth':(214,206,196) if head else (206,190,150),**{k:v for k,v in pal.items() if k not in('camo','shell2')}} | ({'camo':pal['camo']} if 'camo' in pal else {})
    P=np.array(s.p,float);a=np.minimum(P[:,0:3],P[:,3:6]).min(0)-.2;b=np.maximum(P[:,0:3],P[:,3:6]).max(0)+.2;h=.0046 if head else .0072
    solid=P[:,10]!=1;P[solid,6:8]=np.maximum(P[solid,6:8],h*.8);n=np.ceil((b-a)/h).astype(int);g=grid(a,h,n,P,s.D);V,F,_,_=marching_cubes(g,0);V=V*h+a
    import trimesh
    m=trimesh.Trimesh(V,F,process=False);cc=trimesh.graph.connected_components(m.face_adjacency,nodes=np.arange(len(F)),min_len=30);F=F[np.concatenate(cc)];m=trimesh.Trimesh(V,F,process=True);m.remove_unreferenced_vertices();V,F=np.asarray(m.vertices),np.asarray(m.faces)
    o=('head_' if head else 'body_')+name;hi=finish(name,head,s,P,V,F,1500 if head else 2600,256,pal,o);lo=finish(name,head,s,P,V,F,260 if head else 520,64 if head else 128,pal,o+'_far');return hi,lo
if __name__=='__main__':
    names=sys.argv[2:] or ['b:'+n for n in PAL]+['h:'+n for n in HEADS];R=[]
    for q in names:
        k,n=q.split(':');hi,lo=make(n,k=='h');print(q,len(hi['F']),len(lo['F']),flush=True)
        if k=='h': R.append(np.vstack([S.view(hi,18,900,300,330,cy=1.7),S.view(hi,65,900,300,330,cy=1.7),S.view(lo,18,900,300,330,cy=1.7)]))
        else: R.append(np.vstack([S.view(hi,15,210,300,420),S.view(hi,150,210,300,420),S.view(lo,15,210,300,150)]))
    H=max(r.shape[0] for r in R);R=[np.vstack([r,np.zeros((H-r.shape[0],r.shape[1],3))]) for r in R];w=8;rows=[np.hstack(R[i:i+w]+[np.zeros_like(R[0])]*(w-len(R[i:i+w])) if len(R)>w else R[i:i+w]) for i in range(0,len(R),w)]
    Image.fromarray(np.vstack(rows).clip(0,255).astype(np.uint8)).save(sys.argv[1])
