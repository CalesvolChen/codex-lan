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
                        if(answer==DialogResult.Yes && MessageBox.Show(form,"仅限本人设备。允许访问全部项目、管理协作者并审批电脑操作？",Name,MessageBoxButtons.YesNo,MessageBoxIcon.Warning,MessageBoxDefaultButton.Button2)==DialogResult.Yes)Send("review");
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
    void AccessRequest(string command,string suffix,Action<string> done){
        string ticket=Guid.NewGuid().ToString("N"),path=file("access-"+ticket);
        Send(command+" "+ticket+" "+suffix);
        var wait=new Timer{Interval=100};int count=0;
        wait.Tick+=(s,e)=>{
            if(!File.Exists(path)&&++count<240)return;
            wait.Stop();wait.Dispose();
            try{
                string value=File.ReadAllText(path);File.Delete(path);done(value);
            }catch(IOException){MessageBox.Show(form,"未收到电脑服务的确认，请重新打开核对。",Name);}
        };wait.Start();
    }
    void ChangeAccess(string id,string name,string mode,string revision="-",string levels="-"){
        string args=id+" "+mode+" "+revision+" "+levels;
        AccessRequest("impact "+args,"",value=>{
            string[] parts=value.Split(' ');
            if(parts.Length!=6){MessageBox.Show(form,"授权已变化，请重新打开设备管理。",Name);return;}
            string policy="keep";
            if(Array.Exists(parts,x=>x.Length<10&&x!="0")){
                using(var dialog=new Form{Text="调整权限并交接任务",StartPosition=FormStartPosition.CenterParent,
                    ClientSize=new Size(520,228),Font=new Font("Microsoft YaHei UI",10),BackColor=Color.White,
                    FormBorderStyle=FormBorderStyle.FixedDialog,MaximizeBox=false,MinimizeBox=false}){
                    var summary=new Label{Bounds=new Rectangle(20,16,480,88),Text=name+"\r\n执行中 "+parts[1]+"   排队消息 "+parts[2]+"   待审批 "+parts[3]+"   待回答 "+parts[4]+"\r\n"+(parts[5]=="1"?"部分状态或送达结果未确认，请核对电脑端。":"默认保留执行中的任务，暂停相关排队消息，管理员可接管。")};
                    var stop=new CheckBox{Bounds=new Rectangle(20,106,480,48),Text="取消相关排队消息并尝试停止该设备发起的任务，不回滚代码"};
                    var apply=new Button{Bounds=new Rectangle(342,170,152,42),Text="确认调整权限",DialogResult=DialogResult.OK};
                    var cancel=new Button{Bounds=new Rectangle(218,170,110,42),Text="取消",DialogResult=DialogResult.Cancel};
                    dialog.Controls.AddRange(new Control[]{summary,stop,apply,cancel});dialog.CancelButton=cancel;
                    if(dialog.ShowDialog(form)!=DialogResult.OK)return;
                    if(stop.Checked)policy="stop";
                }
            }
            AccessRequest("apply "+args,parts[0]+" "+policy,result=>{
                MessageBox.Show(form,result=="200"?"权限已更新":result=="202"?"权限已更新，部分任务请在电脑核对。":"任务或权限已变化，请重新打开核对。",Name);
            });
        });
    }
    void ProjectAccess(string id,string name){
        string ticket=Guid.NewGuid().ToString("N"),path=file("access-"+ticket);
        Send("catalog "+id+" "+ticket);
        var wait=new Timer{Interval=100};int count=0;
        wait.Tick+=(s,e)=>{
            if(!File.Exists(path)&&++count<50)return;
            wait.Stop();wait.Dispose();
            try{
                string[] lines=File.ReadAllLines(path,Encoding.UTF8);File.Delete(path);
                using(var dialog=new Form{Text="项目权限 · "+name,StartPosition=FormStartPosition.CenterParent,
                    ClientSize=new Size(504,486),Font=new Font("Microsoft YaHei UI",10),BackColor=Color.White,
                    FormBorderStyle=FormBorderStyle.FixedDialog,MaximizeBox=false,MinimizeBox=false}){
                    var rows=new FlowLayoutPanel{Bounds=new Rectangle(16,54,472,354),AutoScroll=true,WrapContents=false,FlowDirection=FlowDirection.TopDown};
                    var note=new Label{Bounds=new Rectangle(22,12,460,40),Text="包括项目内已有和新增会话。可协作允许发起电脑任务，仅授权可信设备。"};
                    var save=new Button{Bounds=new Rectangle(356,425,126,42),Text="保存权限",DialogResult=DialogResult.OK};
                    var cancel=new Button{Bounds=new Rectangle(228,425,118,42),Text="取消",DialogResult=DialogResult.Cancel};
                    dialog.Controls.AddRange(new Control[]{note,rows,save,cancel});dialog.CancelButton=cancel;
                    for(int i=1;i<lines.Length;i++){
                        string[] fields=lines[i].Split('\t');
                        var row=new Panel{Size=new Size(442,40)};
                        var role=new ComboBox{DropDownStyle=ComboBoxStyle.DropDownList,Bounds=new Rectangle(316,6,118,28)};
                        role.Items.AddRange(new object[]{"无权限","仅查看","可协作"});role.SelectedIndex=int.Parse(fields[1]);
                        row.Controls.Add(new Label{Text=fields[0],AutoEllipsis=true,Bounds=new Rectangle(6,7,302,28)});
                        row.Controls.Add(role);rows.Controls.Add(row);
                    }
                    if(dialog.ShowDialog(form)!=DialogResult.OK)return;
                    var levels=new StringBuilder();
                    foreach(Control row in rows.Controls)levels.Append(((ComboBox)row.Controls[1]).SelectedIndex);
                    ChangeAccess(id,name,"grant",lines[0],levels.ToString());
                }
            }catch(IOException){MessageBox.Show(form,"无法读取项目，请重新打开设备管理。",Name);}
        };wait.Start();
    }
    void RenameDevice(string id,string systemName,string alias){
        using(var dialog=new Form{Text="设备备注",ClientSize=new Size(400,190),BackColor=Color.White,
            StartPosition=FormStartPosition.CenterParent,FormBorderStyle=FormBorderStyle.FixedDialog,
            Font=new Font("Microsoft YaHei UI",10),MaximizeBox=false,MinimizeBox=false}){
            var input=new TextBox{Text=alias,MaxLength=40,Bounds=new Rectangle(22,56,356,30)};
            var cancel=new Button{Text="取消",Bounds=new Rectangle(154,133,106,38),DialogResult=DialogResult.Cancel};
            var save=new Button{Text="保存",Bounds=new Rectangle(272,133,106,38),DialogResult=DialogResult.OK};
            dialog.Controls.AddRange(new Control[]{input,
                new Label{Text=systemName,UseMnemonic=false,AutoEllipsis=true,Bounds=new Rectangle(22,18,356,30)},
                new Label{Text="留空跟随移动端名称，备注仅用于这台电脑的配对。",ForeColor=Color.DimGray,Bounds=new Rectangle(22,91,356,40)},cancel,save});
            dialog.AcceptButton=save;dialog.CancelButton=cancel;
            if(dialog.ShowDialog(form)==DialogResult.OK)
                Send("rename "+id+" "+Convert.ToBase64String(Encoding.UTF8.GetBytes(input.Text.Trim())));
        }
    }
    void ShowDevices(){
        var devices=form.PrepareDevices();
        try{
            if(ready&&File.Exists(file("devices.tsv")))
            foreach(string line in File.ReadAllLines(file("devices.tsv"),Encoding.UTF8)){
                var cells=line.Split('\t');if(cells.Length<3||cells[0].Length!=36)continue;
                string id=cells[0],name=cells[1];
                bool allowed=cells[2]=="1";
                string seen=file("last-"+id);
                if(File.Exists(seen)){
                    var stamp=File.GetLastWriteTime(seen);
                    name+=(DateTime.Now-stamp).TotalSeconds<48?" · 在线":" · "+stamp.ToString("MM/dd HH:mm");
                }
                var entry=new ToolStripMenuItem(name.Replace("&","&&")+(allowed?"  管理员":"  协作者"));
                if(cells.Length>=5)entry.DropDownItems.Add("设置设备备注…",null,(o,args)=>RenameDevice(id,cells[3],cells[4]));
                entry.DropDownItems.Add(allowed?"改为协作者并清空授权":"设为管理员",null,(o,args)=>{
                    if(MessageBox.Show(name+(allowed?" 将失去全部项目权限，继续？":" 将能访问全部项目、管理协作者并审批电脑操作，继续？"),Name,MessageBoxButtons.YesNo,MessageBoxIcon.Warning,MessageBoxDefaultButton.Button2)!=DialogResult.Yes)return;
                    if(allowed)ChangeAccess(id,name,"disable");else Send("enable "+id);
                });
                if(!allowed)entry.DropDownItems.Add("分配项目权限…",null,(o,args)=>ProjectAccess(id,name));
                entry.DropDownItems.Add("撤销此设备",null,(o,args)=>{
                    if(MessageBox.Show("撤销 "+name+" 的访问权限？",Name,MessageBoxButtons.YesNo)==DialogResult.Yes)ChangeAccess(id,name,"remove");
                });
                devices.Items.Add(entry);
            }
            if(devices.Items.Count==0)devices.Items.Add("暂无已配对设备").Enabled=false;
        }catch(IOException){
            form.PrepareDevices().Items.Add("设备列表正在更新，请重试").Enabled=false;
        }
        devices.Show(form.Devices,0,form.Devices.Height);
    }
    Form steward;
    void ShowSteward(){
        if(steward!=null&&!steward.IsDisposed){steward.Activate();return;}
        var window=new Form{Text="Codex LAN · 项目管家",StartPosition=FormStartPosition.CenterScreen,
            ClientSize=new Size(620,420),MinimumSize=new Size(460,300),BackColor=Color.White,
            Font=new Font("Microsoft YaHei UI",10),Padding=new Padding(20),Icon=icon.Icon};
        steward=window;
        var tasks=new TextBox{Dock=DockStyle.Fill,Multiline=true,ReadOnly=true,BorderStyle=BorderStyle.None,
            ScrollBars=ScrollBars.Vertical,BackColor=Color.White,ForeColor=Color.FromArgb(34,45,63)};
        var bar=new Panel{Dock=DockStyle.Top,Height=54};
        var refresh=new Button{Text="刷新",Dock=DockStyle.Right,Width=86,Height=34};
        bar.Padding=new Padding(0,0,0,18);
        bar.Controls.Add(refresh);
        bar.Controls.Add(new Label{Text="已登记项目与当前占用",Dock=DockStyle.Fill,TextAlign=ContentAlignment.MiddleLeft});
        window.Controls.Add(tasks);window.Controls.Add(bar);
        refresh.Click+=async(s,e)=>{
            refresh.Enabled=false;
            tasks.Text="正在读取项目…";
            try{
                string text=await System.Threading.Tasks.Task.Run(()=>{
                    var psi=new ProcessStartInfo(node,"desktop/steward/project.mjs overview"){
                        WorkingDirectory=root,UseShellExecute=false,CreateNoWindow=true,
                        RedirectStandardOutput=true,StandardOutputEncoding=Encoding.UTF8};
                    using(var proc=Process.Start(psi)){
                        var result=proc.StandardOutput.ReadToEnd();
                        proc.WaitForExit();
                        if(proc.ExitCode!=0)throw new IOException();
                        return result;
                    }
                });
                if(!window.IsDisposed)tasks.Text=text.Replace("\r\n","\n").Replace("\n",Environment.NewLine);
            }catch{if(!window.IsDisposed)tasks.Text="无法读取协作状态，请检查 Codex LAN 安装目录。";}
            finally{if(!window.IsDisposed)refresh.Enabled=true;}
        };
        window.Show();refresh.PerformClick();
    }
    void RelayConsole(){
        // The machine owner configures the SSH alias and pins the host outside the checkout.
        string ssh=Path.Combine(Environment.SystemDirectory,"OpenSSH","ssh.exe");
        try{
            using(Process.Start(new ProcessStartInfo(ssh,
                "-t -o StrictHostKeyChecking=yes -o ForwardAgent=no -o ClearAllForwardings=yes codex-relay-admin /opt/codex-lan-relay/manage"){
                UseShellExecute=true,WorkingDirectory=Environment.SystemDirectory
            })){}
        }catch{MessageBox.Show("请检查 Windows OpenSSH 和中继管理配置。",Name);}
    }
    void Setup(System.Threading.EventWaitHandle evt,bool show){
        signal=evt;
        var menu=new ContextMenuStrip();
        info=Item(menu,"等待检测",()=>{});info.Enabled=false;
        menu.Items.Add(new ToolStripSeparator());
        Item(menu,"设备管理 / 扫码配对",Open);
        if(Environment.GetEnvironmentVariable("CODEX_LAN_RELAY_ADMIN")=="1")
            Item(menu,"中继邀请与撤销",RelayConsole);
        Item(menu,"项目管家",ShowSteward);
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
