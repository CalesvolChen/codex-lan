package lan.codex.mobile;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.util.UUID;

public final class LocalFiles extends ContentProvider{
 public boolean onCreate(){return true;}
 static Uri make(Context c,String suffix){return Uri.parse("content://"+c.getPackageName()+".files/"+UUID.randomUUID()+suffix);}
 static File file(Context c,Uri uri){
  String name=uri.getLastPathSegment();
  if(name==null||!name.matches("[a-f0-9-]{36}[.][a-zA-Z0-9]{1,10}"))throw new IllegalArgumentException();
  return new File(c.getCacheDir(),name);
 }
 public String getType(Uri u){String s=u.getLastPathSegment();String t=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(s.substring(s.lastIndexOf('.')+1));return t==null?"application/octet-stream":t;}
 public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{return ParcelFileDescriptor.open(file(getContext(),uri),ParcelFileDescriptor.parseMode(mode));}
 public Cursor query(Uri u,String[] p,String w,String[] a,String order){
  File f=file(getContext(),u);MatrixCursor c=new MatrixCursor(new String[]{"_display_name","_size"});c.addRow(new Object[]{f.getName(),f.length()});return c;
 }
 public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
 public int update(Uri u,ContentValues v,String x,String[] a){return 0;}
 public int delete(Uri u,String x,String[] a){return 0;}
}
