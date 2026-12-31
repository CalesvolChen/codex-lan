using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Windows.Forms;

// The form owns its controls. The tray owns the connection and pairing lifecycle.
sealed class DeviceWindow : Form {
    static readonly Color Ink=Color.FromArgb(25,27,32), Muted=Color.FromArgb(99,106,119);
    static readonly Color Soft=Color.FromArgb(244,246,249), Green=Color.FromArgb(9,124,94);
    internal readonly PictureBox Code=new PictureBox();
    internal readonly Button Primary=new ActionButton(false), CancelCode=new ActionButton(true);
    internal readonly Button Devices=new ActionButton(true){Text="已配对设备与权限",Bounds=new Rectangle(190,190,226,44)};
    // WinForms still uses the menu after Closed while unwinding a submenu click.
    // Keep it alive for the window's lifetime, refreshing only the entries.
    readonly ContextMenuStrip deviceMenu=new ContextMenuStrip();
    internal ContextMenuStrip PrepareDevices(){
        if(deviceMenu.Visible)deviceMenu.Close();
        while(deviceMenu.Items.Count>0)deviceMenu.Items[0].Dispose();
        return deviceMenu;
    }
    protected override void Dispose(bool disposing){
        if(disposing)deviceMenu.Dispose();
        base.Dispose(disposing);
    }
    readonly Label state,caption,detail,hint;
    bool connected,showCode;

    public DeviceWindow(){
        Text="Codex LAN  ·  设备管理";
        AutoScaleMode=AutoScaleMode.None;
        StartPosition=FormStartPosition.CenterScreen;
        FormBorderStyle=FormBorderStyle.FixedSingle;
        MaximizeBox=false;
        DoubleBuffered=true;
        BackColor=Color.White;
        Font=new Font("Microsoft YaHei UI",10);
        ClientSize=new Size(440,288);
        MakeLabel("Codex LAN",80,21,260,30,15,true,Ink);
        state=MakeLabel("",95,49,320,22,9,false,Muted);
        caption=MakeLabel("",42,102,360,24,10,false,Muted);
        detail=MakeLabel("",42,130,360,30,13,true,Ink);
        hint=MakeLabel("",18,241,404,26,9,false,Muted);
        hint.TextAlign=ContentAlignment.MiddleCenter;
        Code.Bounds=new Rectangle(68,177,304,304);
        Code.SizeMode=PictureBoxSizeMode.Zoom;
        Code.AccessibleName="一次性设备配对码";
        Code.Visible=CancelCode.Visible=false;
        Primary.Bounds=new Rectangle(24,190,156,44);
        CancelCode.Bounds=new Rectangle(24,490,128,44);
        CancelCode.Text="取消配对码";
        Controls.AddRange(new Control[]{Code,Primary,CancelCode,Devices});
    }

    Label MakeLabel(string text,int x,int y,int width,int h,float size,bool bold,Color color){
        var label=new Label{
            Bounds=new Rectangle(x,y,width,h),Text=text,AutoEllipsis=true,
            TextAlign=ContentAlignment.MiddleLeft,BackColor=Color.Transparent,ForeColor=color,
            Font=new Font("Microsoft YaHei UI",size,bold?FontStyle.Bold:FontStyle.Regular)
        };
        Controls.Add(label);return label;
    }

    internal void Present(string status,string endpoint,bool ready,bool qr,bool review){
        if(showCode!=qr){
            SuspendLayout();showCode=qr;
            ClientSize=new Size(440,qr?586:288);
            Primary.Bounds=qr?new Rectangle(164,490,252,44):new Rectangle(24,190,156,44);
            hint.Top=qr?541:241;
            Code.Visible=CancelCode.Visible=qr;Devices.Visible=!qr;
            ResumeLayout();
            if(Visible){var area=Screen.FromControl(this).WorkingArea;Top=Math.Max(area.Top,Math.Min(Top,area.Bottom-Height));}
            Invalidate();
        }
        if(connected!=ready){connected=ready;Invalidate(new Rectangle(77,51,17,18));}
        state.Text=status;
        caption.Text=qr?(review?"管理员 · 全部项目、审批和授权 · 请勿分享":"协作者 · 配对后需分配项目 · 请勿分享"):ready?"本机局域网地址":"等待连接";
        detail.Text=qr?"用手机扫码添加设备":ready?endpoint:"请保持 Codex 在电脑上运行";
        hint.Text=qr?"仅可使用一次，生成后 5 分钟内有效":"关闭窗口后，Codex LAN 会留在系统托盘";
        Primary.Text=qr?"查看手动配对串":"添加设备";
        Primary.Enabled=Devices.Enabled=ready;
    }
    internal static Form RolePicker(){
        var dialog=new Form{Text="添加设备",ClientSize=new Size(398,242),StartPosition=FormStartPosition.CenterParent,
            ShowInTaskbar=false,ShowIcon=false,FormBorderStyle=FormBorderStyle.FixedDialog,MaximizeBox=false,MinimizeBox=false,
            AutoScaleMode=AutoScaleMode.None,BackColor=Color.White,Font=new Font("Microsoft YaHei UI",10)};
        var header=new Label{Text="允许新设备做什么？",Bounds=new Rectangle(22,18,360,34),
            Font=new Font("Microsoft YaHei UI",14,FontStyle.Bold),ForeColor=Ink};
        var note=new Label{Text="协作者默认无项目权限，配对后再分配。管理员可访问全部项目、审批操作并管理协作者。",
            Bounds=new Rectangle(23,60,352,58),ForeColor=Muted};
        var chat=new ActionButton(false){Text="协作者",Bounds=new Rectangle(24,128,168,43),DialogResult=DialogResult.No};
        var review=new ActionButton(true){Text="管理员",Bounds=new Rectangle(206,128,168,43),DialogResult=DialogResult.Yes};
        var cancel=new ActionButton(true){Text="取消",Bounds=new Rectangle(24,181,350,40),DialogResult=DialogResult.Cancel};
        dialog.Controls.AddRange(new Control[]{header,note,chat,review,cancel});dialog.CancelButton=cancel;
        return dialog;
    }
    static void Round(Graphics g,Color color,Rectangle rect,int radius){
        int d=radius*2;
        using(var path=new GraphicsPath())
        using(var brush=new SolidBrush(color)){
            path.AddArc(rect.X,rect.Y,d,d,180,90);path.AddArc(rect.Right-d,rect.Y,d,d,270,90);
            path.AddArc(rect.Right-d,rect.Bottom-d,d,d,0,90);path.AddArc(rect.X,rect.Bottom-d,d,d,90,90);
            path.CloseFigure();g.FillPath(brush,path);
        }
    }
    protected override void OnPaint(PaintEventArgs e){
        base.OnPaint(e);
        var g=e.Graphics;g.SmoothingMode=SmoothingMode.AntiAlias;
        Round(g,Color.FromArgb(25,31,43),new Rectangle(24,25,44,44),13);
        using(var pen=new Pen(Color.White,3)){
            pen.StartCap=pen.EndCap=LineCap.Round;pen.LineJoin=LineJoin.Round;
            g.DrawLines(pen,new Point[]{new Point(35,40),new Point(42,47),new Point(35,54)});
            g.DrawLine(pen,46,54,55,54);
        }
        using(var dot=new SolidBrush(Color.FromArgb(124,169,255)))g.FillEllipse(dot,51,38,6,6);
        using(var dot=new SolidBrush(connected?Green:Muted))g.FillEllipse(dot,83,56,7,7);
        Round(g,Soft,new Rectangle(24,89,392,82),16);
    }

    sealed class ActionButton : Button {
        readonly bool secondary;
        bool hover;
        internal ActionButton(bool secondary){
            this.secondary=secondary;
            FlatStyle=FlatStyle.Flat;FlatAppearance.BorderSize=0;Cursor=Cursors.Hand;
            BackColor=Color.White;Font=new Font("Microsoft YaHei UI",10,FontStyle.Bold);
        }
        protected override void OnMouseEnter(EventArgs e){base.OnMouseEnter(e);hover=true;Invalidate();}
        protected override void OnMouseLeave(EventArgs e){base.OnMouseLeave(e);hover=false;Invalidate();}
        protected override void OnPaint(PaintEventArgs e){
            var g=e.Graphics;g.SmoothingMode=SmoothingMode.AntiAlias;g.Clear(Color.White);
            var fill=secondary?(hover?Color.FromArgb(229,233,238):Soft):(hover?Color.FromArgb(53,58,66):Ink);
            Round(g,Enabled?fill:Soft,new Rectangle(0,0,Width-1,Height-1),20);
            TextRenderer.DrawText(g,Text,Font,ClientRectangle,!Enabled?Muted:secondary?Ink:Color.White,
                TextFormatFlags.HorizontalCenter|TextFormatFlags.VerticalCenter);
            if(Focused&&ShowFocusCues)ControlPaint.DrawFocusRectangle(g,new Rectangle(15,6,Width-30,Height-12),secondary?Ink:Color.White,fill);
        }
    }
}
