using System;
using System.IO;
using System.Text;
using System.Drawing;
using System.Diagnostics;
using System.Windows.Forms;
using System.Runtime.InteropServices;
using Microsoft.Win32;

sealed class Tray : ApplicationContext {
    const string Name="Codex LAN";
    const string Run=@"Software\Microsoft\Windows\CurrentVersion\Run";
    const string Arg="--login";
    static string launch="\""+Application.ExecutablePath+"\" "+Arg;
    static string root=Path.GetFullPath(Path.Combine(AppDomain.CurrentDomain.BaseDirectory,".."));
    static string data=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"CodexLAN","phone");
    static readonly string node=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),"nodejs","node.exe");
    static string file(string n){return Path.Combine(data,n);}
    static bool paired {get{return File.Exists(file("device"));}}
    static int session=Process.GetCurrentProcess().SessionId;
    [DllImport("iphlpapi.dll")]
    static extern uint GetExtendedTcpTable(IntPtr p,ref int size,bool sort,int family,int type,uint reserved);
    // MIB_TCPROW_OWNER_PID, IPv4 listeners only.
    static int Owner(){
        int size=0;
        GetExtendedTcpTable(IntPtr.Zero,ref size,false,2,3,0);
        if(size<4)return 0;
        IntPtr buf=Marshal.AllocHGlobal(size);
        try{
            if(GetExtendedTcpTable(buf,ref size,false,2,3,0)!=0)return 0;
            int count=Marshal.ReadInt32(buf);
            for(int i=0;i<count;i++){
                int off=4+24*i;
                if(Marshal.ReadInt32(buf,off+4)==0x0100007f &&
                   256*Marshal.ReadByte(buf,off+8)+Marshal.ReadByte(buf,off+9)==9336)
                    return Marshal.ReadInt32(buf,off+20);
            }
            return 0;
        }finally{Marshal.FreeHGlobal(buf);}
    }
    static bool IsCodex(int pid){
        if(pid<=0)return false;
        try{
            using(var p=Process.GetProcessById(pid)){
                string path=p.MainModule.FileName;
                return p.SessionId==session && path.StartsWith(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),"WindowsApps","OpenAI.Codex_"),StringComparison.OrdinalIgnoreCase)
                  && path.EndsWith(@"__2p2nqsd0c76g0\app\ChatGPT.exe",StringComparison.OrdinalIgnoreCase);
            }
        }catch{return false;}
    }
    static bool Startup(bool? enable){
        using(var key=Registry.CurrentUser.CreateSubKey(Run)){
            string current=key.GetValue("CodexLAN") as string;
            if(enable.HasValue){
                if(current!=null && current!=launch)throw new IOException("同名启动项已存在，未覆盖。");
                if(enable.Value)key.SetValue("CodexLAN",launch);
                else key.DeleteValue("CodexLAN",false);
            }
            return (string)key.GetValue("CodexLAN")==launch;
        }
    }
    volatile Process child;
    int owner;
    string state="";
    bool paused,testing,stopping,requestPair;
    volatile bool ready;
    volatile string release="等待服务";
    DateTime retry=DateTime.MinValue,nextCheck=DateTime.MinValue;
    NotifyIcon icon=new NotifyIcon();
    Timer timer=new Timer();
    ToolStripMenuItem info,pause,login;
    DeviceWindow form;
    string imageKey="";
    System.Threading.EventWaitHandle signal;
    void State(string s){
        if(state==s)return;
        state=s;
        if(!testing){info.Text=s;icon.Text=Name+" · "+s;}
        Directory.CreateDirectory(data);
        File.WriteAllText(file("tray.status"),DateTime.Now.ToString("s")+" "+s+" host="+owner+" child="+(child==null?0:child.Id));
    }
    void Stop(){
        ready=false;
        if(child!=null){
            try{
                if(!child.HasExited){
                    child.StandardInput.Close();
                    if(!child.WaitForExit(1500)){child.Kill();child.WaitForExit(1500);}
                }
            }catch{}finally{child.Dispose();child=null;}
        }
        owner=0;
    }
    string Port(){return Environment.GetEnvironmentVariable("CODEX_LAN_PORT")??"18773";}
    string Address(){
        string fallback="127.0.0.1";
        foreach(var nic in System.Net.NetworkInformation.NetworkInterface.GetAllNetworkInterfaces()){
            if(nic.OperationalStatus!=System.Net.NetworkInformation.OperationalStatus.Up)continue;
            var props=nic.GetIPProperties();
            foreach(var u in props.UnicastAddresses){
                var ip=u.Address;var b=ip.GetAddressBytes();
                if(b.Length!=4||!(b[0]==10||b[0]==192&&b[1]==168||b[0]==172&&b[1]>=16&&b[1]<=31))continue;
                fallback=ip.ToString();
                if(props.GatewayAddresses.Count>0)return fallback;
            }
        }
        return fallback;
    }
    void Start(int pid){
        var psi=new ProcessStartInfo(node, "desktop/server.mjs "+(testing?"--test --qr-test":Address())+" --tray"){
            WorkingDirectory=root,UseShellExecute=false,CreateNoWindow=true,RedirectStandardInput=true,
            RedirectStandardOutput=true,RedirectStandardError=true
        };
        if(!testing)using(var app=Process.GetProcessById(pid)){
            var match=System.Text.RegularExpressions.Regex.Match(app.MainModule.FileName,@"OpenAI\.Codex_([0-9.]+)_");
            if(match.Success)psi.EnvironmentVariables["CODEX_LAN_DESKTOP_VERSION"]=match.Groups[1].Value;
        }
        var p=new Process{StartInfo=psi};
        p.OutputDataReceived+=(s,e)=>{
            if(p==child && e.Data!=null && e.Data.StartsWith("Codex LAN ready ")){release=e.Data.Split(' ')[3];ready=true;}
        };
        p.Start();child=p;owner=pid;
        p.BeginOutputReadLine();p.BeginErrorReadLine();
    }
    void Follow(int pid){
        if(child!=null && (pid!=owner||paused||child.HasExited)){
            bool failed=pid==owner&&!paused;
            Stop();
            retry=failed?DateTime.UtcNow.AddSeconds(20):DateTime.MinValue;
        }
        if(paused){State("已暂停");return;}
        if(pid==0){State("等待 Codex · 本机端口 9336");return;}
        if(child==null && DateTime.UtcNow>=retry){
            try{Start(pid);}catch{retry=DateTime.UtcNow.AddSeconds(20);}
        }
        State(child==null?"启动失败 · 请检查 IP 和端口":!ready?"启动中":paired?"运行中 · 已配对":"运行中 · 待配对");
    }
    void Tick(){
        if(stopping)return;
        if(DateTime.UtcNow>=nextCheck){
            int pid=Owner();Follow(IsCodex(pid)?pid:0);
            nextCheck=DateTime.UtcNow.AddSeconds(2);
        }
        if(signal.WaitOne(0))Open();
        if(form!=null && form.Visible)UpdatePanel();
    }
    void Send(string command){
        if(child!=null&&ready&&!child.HasExited){
            child.StandardInput.WriteLine(command);child.StandardInput.Flush();
        }
    }
    void UpdatePanel(){
        if(requestPair&&ready){requestPair=false;if(!paired)Send("pair");}
        bool qr=ready&&File.Exists(file("pair.txt"))&&File.Exists(file("pair.png"));
        string key=qr?File.GetLastWriteTimeUtc(file("pair.png")).Ticks.ToString():"";
        if(key!=imageKey){
            if(form.Code.Image!=null){form.Code.Image.Dispose();form.Code.Image=null;}
            if(qr){
                try{using(var stream=new MemoryStream(File.ReadAllBytes(file("pair.png"))))
                    using(var img=Image.FromStream(stream))form.Code.Image=new Bitmap(img);}
                catch{return;}
            }
            imageKey=key;
        }
        bool review=qr&&File.Exists(file("pair-role"))&&File.ReadAllText(file("pair-role"))=="review";
        form.Present(state,ready&&!qr?Address()+":"+Port():"",ready,qr,review);
    }
    void Open(){
        if(form==null){
            form=new DeviceWindow();
            form.Icon=icon.Icon;
            form.FormClosing+=(s,e)=>{if(!stopping&&e.CloseReason==CloseReason.UserClosing){e.Cancel=true;form.Hide();}};
            form.CancelCode.Click+=(s,e)=>Send("cancel");
            form.Devices.Click+=(s,e)=>ShowDevices();
            form.Primary.Click+=(s,e)=>{
                if(File.Exists(file("pair.txt"))){
                    using(var f=new Form{Text="一次性配对串 · 请勿分享",ClientSize=new Size(460,112),StartPosition=FormStartPosition.CenterParent}){
                        f.Controls.Add(new TextBox{ReadOnly=true,Multiline=true,Dock=DockStyle.Fill,Text=File.ReadAllText(file("pair.txt"))});
                        f.ShowDialog(form);
                    }
                }else{
                    using(var prompt=DeviceWindow.RolePicker()){
                        var answer=prompt.ShowDialog(form);
                        if(answer==DialogResult.Yes)Send("review");
                        else if(answer==DialogResult.No)Send("pair");
                    }
                }
            };
        }
        requestPair=false;
        UpdatePanel();form.Show();form.WindowState=FormWindowState.Normal;form.Activate();
    }
    ToolStripMenuItem Item(ContextMenuStrip m,string title,Action run){
        var i=new ToolStripMenuItem(title);m.Items.Add(i);
        i.Click+=(s,e)=>run();return i;
    }
    static Icon Mark(){
        using(var b=new Bitmap(32,32)){
            using(var g=Graphics.FromImage(b)){
                g.SmoothingMode=System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
                g.Clear(Color.FromArgb(25,31,43));
                using(var pen=new Pen(Color.White,3)){
                    g.DrawLines(pen,new Point[]{new Point(6,9),new Point(13,16),new Point(6,23)});
                    g.DrawLine(pen,16,23,26,23);
                }
                using(var dot=new SolidBrush(Color.FromArgb(124,169,255)))g.FillEllipse(dot,20,7,6,6);
            }
            IntPtr h=b.GetHicon();try{return (Icon)Icon.FromHandle(h).Clone();}finally{DestroyIcon(h);}
        }
    }
    [DllImport("user32.dll")]static extern bool DestroyIcon(IntPtr h);
    void ShowDevices(){
        var devices=new ContextMenuStrip();
        devices.Closed+=(s,e)=>devices.Dispose();
        try{
            if(ready&&File.Exists(file("devices.tsv")))
            foreach(string line in File.ReadAllLines(file("devices.tsv"),Encoding.UTF8)){
                var cells=line.Split('\t');if(cells.Length!=3||cells[0].Length!=36)continue;
                string id=cells[0],name=cells[1]+" · "+id.Substring(0,5);
                bool allowed=cells[2]=="1";
                string seen=file("last-"+id);
                if(File.Exists(seen)){
                    var stamp=File.GetLastWriteTime(seen);
                    name+=(DateTime.Now-stamp).TotalSeconds<48?" · 在线":" · "+stamp.ToString("MM/dd HH:mm");
                }
                var entry=new ToolStripMenuItem(name+(allowed?"  可审批":"  仅会话"));
                entry.DropDownItems.Add(allowed?"关闭审批权限":"开启审批权限",null,(o,args)=>{
                    if(!allowed&&MessageBox.Show("允许 "+name+" 在手机端审批操作？",Name,MessageBoxButtons.YesNo)!=DialogResult.Yes)return;
                    Send((allowed?"disable ":"enable ")+id);
                });
                entry.DropDownItems.Add("撤销此设备",null,(o,args)=>{
                    if(MessageBox.Show("撤销 "+name+" 的访问权限？",Name,MessageBoxButtons.YesNo)==DialogResult.Yes)Send("remove "+id);
                });
                devices.Items.Add(entry);
            }
            if(devices.Items.Count==0)devices.Items.Add("暂无已配对设备").Enabled=false;
        }catch(IOException){
            devices.Items.Clear();devices.Items.Add("设备列表正在更新，请重试").Enabled=false;
        }
        devices.Show(form.Devices,0,form.Devices.Height);
    }
    void Setup(System.Threading.EventWaitHandle evt,bool show){
        signal=evt;
        var menu=new ContextMenuStrip();
        info=Item(menu,"等待检测",()=>{});info.Enabled=false;
        menu.Items.Add(new ToolStripSeparator());
        Item(menu,"设备管理 / 扫码配对",Open);
        Item(menu,"连接诊断与版本",()=>MessageBox.Show("Codex LAN "+release+"  ·  "+Address()+":"+Port()+Environment.NewLine+info.Text+Environment.NewLine+"Codex PID "+owner+"  ·  "+(ready?"服务就绪":"服务未连接"),Name));
        pause=Item(menu,"暂停服务",()=>{
            paused=!paused;pause.Text=paused?"恢复服务":"暂停服务";retry=nextCheck=DateTime.MinValue;Tick();
        });
        Item(menu,"重新连接 Codex",()=>{Stop();paused=false;pause.Text="暂停服务";retry=nextCheck=DateTime.MinValue;Tick();});
        login=Item(menu,"登录后自动跟随",()=>{login.Checked=Startup(!login.Checked);});
        login.Checked=Startup(null);
        menu.Items.Add(new ToolStripSeparator());
        Item(menu,"退出 Codex LAN",()=>ExitThread());
        icon.Icon=Mark();icon.ContextMenuStrip=menu;icon.DoubleClick+=(s,e)=>Open();icon.Visible=true;
        timer.Interval=600;timer.Tick+=(s,e)=>Tick();
        Tick();timer.Start();if(show)Open();
    }
    protected override void ExitThreadCore(){
        stopping=true;timer.Stop();icon.Visible=false;icon.Dispose();Stop();
        if(form!=null)form.Dispose();
        base.ExitThreadCore();
    }
    void Check(){
        testing=true;
        data=Path.Combine(Environment.GetEnvironmentVariable("LOCALAPPDATA"),"CodexLAN","sandbox");
        try{
            Follow(0);
            for(int n=0;n<2;n++){
                int target=700+n;
                Follow(target);
                for(int i=0;i<100&&!ready;i++)System.Threading.Thread.Sleep(100);
                if(!ready)throw new Exception("start");
                if(n==1 && File.Exists(file("pair.txt")))throw new Exception("stale pairing");
                Follow(target);int id=child.Id;
                Follow(target);if(child.Id!=id)throw new Exception("duplicate");
                if(n==0){
                    Send("pair");
                    for(int i=0;i<150&&!File.Exists(file("pair.txt"));i++)System.Threading.Thread.Sleep(100);
                    if(!File.Exists(file("pair.png")))throw new Exception("pair");
                    paused=true;Follow(target);paused=false;
                }else Follow(0);
                if(child!=null)throw new Exception("stop");
                foreach(var ep in System.Net.NetworkInformation.IPGlobalProperties.GetIPGlobalProperties().GetActiveTcpListeners())
                    if(ep.Port==18774)throw new Exception("listener");
            }
        }finally{Stop();}
    }
    [STAThread] static int Main(string[] args){
        string mode=args.Length>0?args[0]:"";
        try{
            Application.EnableVisualStyles();
            if(mode=="--check"){new Tray().Check();return 0;}
            if(mode=="--detect"){return IsCodex(Owner())?0:2;}
            if(mode=="--install"){Startup(true);return 0;}
            if(mode=="--uninstall"){Startup(false);return 0;}
            bool fresh;
            using(var evt=new System.Threading.EventWaitHandle(false,System.Threading.EventResetMode.AutoReset,@"Local\CodexLAN.Tray.18773",out fresh)){
                if(!fresh){if(mode!=Arg)evt.Set();return 0;}
                var app=new Tray();
                Application.ThreadException+=(s,e)=>{app.State("操作失败 · 请重新连接");};
                app.Setup(evt,mode!=Arg);Application.Run(app);
            }
            return 0;
        }catch(Exception e){
            if(mode=="")MessageBox.Show(e.Message,Name);
            else File.WriteAllText(Path.Combine(root,"work","tray-error.txt"),e.GetType().Name+" "+e.Message);
            return 1;
        }
    }
}
