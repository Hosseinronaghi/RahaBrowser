package com.raha.browser.tv;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.documentfile.provider.DocumentFile;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class LocalMediaActivity extends AppCompatActivity {
    private record MediaEntry(String name, Uri uri, File file, boolean directory, String mime) {}

    private final List<MediaEntry> entries = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private TextView status;
    private File currentDirectory;
    private File selectedRoot;
    private volatile int sort;
    private final java.util.Map<String,Uri> subtitles=new java.util.HashMap<>();
    private String stem(String name){
        int dot=name.lastIndexOf('.');
        return (dot<0?name:name.substring(0,dot)).toLowerCase(Locale.ROOT);
    }
    private boolean subtitle(String name){
        return name!=null&&name.toLowerCase(Locale.ROOT).matches(".*[.](srt|vtt|ttml|ssa|ass)$");
    }
    private void sortEntries(List<MediaEntry> items){
        Comparator<MediaEntry> byName=(a,b)->EpisodeOrder.compare(a.name(),b.name());
        Comparator<MediaEntry> order=sort==1?byName.reversed():sort==2?
            Comparator.comparing((MediaEntry e)->String.valueOf(e.mime())).thenComparing(byName):byName;
        items.sort(Comparator.comparing((MediaEntry e)->!e.directory()).thenComparing(order));
    }
    private DocumentFile currentDocument;
    private final java.util.Map<String,DocumentFile> documentNodes=new java.util.HashMap<>();
    private final java.util.concurrent.ExecutorService scanner=java.util.concurrent.Executors.newSingleThreadExecutor();
    private int scanGeneration;
    private final java.util.ArrayDeque<DocumentFile> documentParents=new java.util.ArrayDeque<>();

    private final ActivityResultLauncher<Uri> folderPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(), this::onFolderSelected);
    private final ActivityResultLauncher<String[]> filePicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::openUri);
    private final ActivityResultLauncher<String[]> permissions = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> showStorageRoots());

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){@Override public void handleOnBackPressed(){if(currentDocument!=null||currentDirectory!=null)goUp();else finish();}});
        setContentView(R.layout.activity_local_media);
        FontManager.apply(this, findViewById(android.R.id.content));

        status = findViewById(R.id.localMediaStatus);
        ListView list = findViewById(R.id.mediaList);
        adapter = new ArrayAdapter<>(this, R.layout.tv_list_row, new ArrayList<>());
        list.setAdapter(adapter);
        findViewById(R.id.mediaSort).setOnClickListener(v->new TvDialog(this).setTitle(R.string.sort_by)
            .setSingleChoiceItems(new String[]{getString(R.string.sort_name),getString(R.string.sort_reverse),getString(R.string.sort_type)},sort,
                (d,w)->{sort=w;
                    if(!entries.isEmpty()){
                        int token=++scanGeneration;
                        var copy=new ArrayList<>(entries);
                        scanner.execute(()->{sortEntries(copy);runOnUiThread(()->{
                            if(token==scanGeneration&&!isDestroyed()){entries.clear();entries.addAll(copy);refreshList();}
                        });});
                    }d.dismiss();}).show());

        findViewById(R.id.localMediaClose).setOnClickListener(v -> finish());
        findViewById(R.id.localMediaUp).setOnClickListener(v -> goUp());
        findViewById(R.id.selectFolderButton).setOnClickListener(v -> launchFolderPicker());
        findViewById(R.id.selectSingleFileButton).setOnClickListener(v -> launchFilePicker());
        findViewById(R.id.scanStorageButton).setOnClickListener(v -> requestAndScan());
        list.setOnItemClickListener((parent, view, position, id) -> open(entries.get(position)));

        requestAndScan();
    }

    private void launchFolderPicker() {
        try {
            folderPicker.launch(null);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.file_picker_unavailable, Toast.LENGTH_LONG).show();
            requestAndScan();
        }
    }

    private void launchFilePicker() {
        try {
            filePicker.launch(new String[]{"video/*", "audio/*", "image/*"});
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.file_picker_unavailable, Toast.LENGTH_LONG).show();
            requestAndScan();
        }
    }

    private void requestAndScan() {
        List<String> needed = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            addIfMissing(needed, Manifest.permission.READ_MEDIA_VIDEO);
            addIfMissing(needed, Manifest.permission.READ_MEDIA_AUDIO);
            addIfMissing(needed, Manifest.permission.READ_MEDIA_IMAGES);
        } else {
            addIfMissing(needed, Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        if (needed.isEmpty()) showStorageRoots();
        else permissions.launch(needed.toArray(new String[0]));
    }

    private void addIfMissing(List<String> needed, String permission) {
        if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) needed.add(permission);
    }

    private void showStorageRoots() {
        scanGeneration++;
        currentDocument=null;documentParents.clear();documentNodes.clear();subtitles.clear();selectedRoot=null;
        currentDirectory = null;
        entries.clear();
        Set<String> seen = new LinkedHashSet<>();
        addRoot(Environment.getExternalStorageDirectory(), seen);
        File[] appExternal = getExternalFilesDirs(null);
        if (appExternal != null) {
            for (File dir : appExternal) {
                if (dir == null) continue;
                File root = storageRootOf(dir);
                addRoot(root, seen);
            }
        }
        addChildrenOf(new File("/storage"), seen);
        addChildrenOf(new File("/mnt/media_rw"), seen);
        entries.sort(Comparator.comparing(e -> e.name().toLowerCase(Locale.ROOT)));
        refreshList();
        status.setText(entries.isEmpty() ? R.string.no_storage_found : R.string.storage_roots);
    }

    private void addChildrenOf(File parent, Set<String> seen) {
        File[] children;
        try { children = parent.listFiles(); } catch (Exception e) { return; }
        if (children == null) return;
        for (File child : children) if (child.isDirectory()) addRoot(child, seen);
    }

    private void addRoot(File root, Set<String> seen) {
        if (root == null) return;
        try {
            String key = root.getCanonicalPath();
            if (!seen.add(key) || !root.exists() || !root.isDirectory() || !root.canRead()) return;
            String name = root.getName().isBlank() ? key : root.getName();
            entries.add(new MediaEntry("▣ " + name, null, root, true, null));
        } catch (Exception ignored) {}
    }

    private File storageRootOf(File file) {
        File current = file;
        while (current != null && current.getParentFile() != null) {
            File parent = current.getParentFile();
            if ("Android".equals(current.getName())) return parent;
            current = parent;
        }
        return file;
    }

    private void browse(File directory) {
        int generation=++scanGeneration;
        currentDocument=null;
        currentDirectory=directory;
        entries.clear();
        refreshList();
        status.setText(directory.getAbsolutePath());
        scanner.execute(()->{
            List<MediaEntry> found=new ArrayList<>();java.util.Map<String,Uri> sidecars=new java.util.HashMap<>();
            try{
                File[] files=directory.listFiles();
                if(files!=null)for(File file:files){
                    if(Thread.currentThread().isInterrupted())return;
                    if(!file.canRead()||file.isHidden())continue;
                    if(file.isDirectory())found.add(new MediaEntry("▣ "+file.getName(),null,file,true,null));
                    else if(subtitle(file.getName()))sidecars.put(stem(file.getName()),Uri.fromFile(file));
                    else if(supported(file.getName(),null))found.add(new MediaEntry(file.getName(),Uri.fromFile(file),file,false,guessMime(file.getName())));
                }
            }catch(SecurityException ignored){}
            sortEntries(found);
            runOnUiThread(()->{
                if(isDestroyed()||generation!=scanGeneration)return;
                entries.addAll(found);subtitles.clear();subtitles.putAll(sidecars);
                refreshList();
                if(entries.isEmpty())status.setText(R.string.no_media);
            });
        });
    }

    private void onFolderSelected(Uri uri) {
        if (uri == null) return;
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {}
        DocumentFile root = DocumentFile.fromTreeUri(this, uri);
        documentParents.clear();
        if(root!=null)browseDocument(root);
    }
    private void browseDocument(DocumentFile folder){
        currentDirectory=null;currentDocument=folder;entries.clear();refreshList();status.setText(folder.getName());
        final int generation=++scanGeneration;
        scanner.execute(()->{
            List<MediaEntry> found=new ArrayList<>();java.util.Map<String,Uri> sidecars=new java.util.HashMap<>();java.util.Map<String,DocumentFile> nodes=new java.util.HashMap<>();
            try{for(DocumentFile child:folder.listFiles()){
                if(Thread.currentThread().isInterrupted())return;
                boolean directory=child.isDirectory();
                String name=child.getName(),mime=child.getType();
                if(!directory&&subtitle(name)){sidecars.put(stem(name),child.getUri());continue;}
                if(directory||supported(name,mime)){
                    if(!directory&&name!=null&&(mime==null||mime.equals("application/octet-stream")))mime=guessMime(name);
                    found.add(new MediaEntry((directory?"▣ ":"")+(name==null?getString(R.string.unnamed_file):name),child.getUri(),null,directory,mime));nodes.put(child.getUri().toString(),child);
                }
            }}catch(SecurityException ignored){}
            sortEntries(found);
            runOnUiThread(()->{if(isDestroyed()||generation!=scanGeneration)return;entries.clear();entries.addAll(found);documentNodes.clear();documentNodes.putAll(nodes);subtitles.clear();subtitles.putAll(sidecars);refreshList();if(entries.isEmpty())status.setText(R.string.no_media);});
        });
    }

    private void refreshList() {
        List<String> names = new ArrayList<>();
        for (MediaEntry entry : entries) names.add(entry.name());
        adapter.setNotifyOnChange(false);adapter.clear();
        adapter.addAll(names);
        adapter.notifyDataSetChanged();
    }

    private void goUp() {
        if(currentDocument!=null){if(!documentParents.isEmpty())browseDocument(documentParents.pop());else{currentDocument=null;showStorageRoots();}return;}
        if (currentDirectory == null) { showStorageRoots(); return; }
        File parent = currentDirectory.getParentFile();
        if (currentDirectory.equals(selectedRoot)||parent == null || "/".equals(parent.getAbsolutePath())) showStorageRoots();
        else browse(parent);
    }

    private void open(MediaEntry entry) {
        if(entry.directory()&&entry.uri()!=null){DocumentFile child=documentNodes.get(entry.uri().toString());if(child!=null){documentParents.push(currentDocument);browseDocument(child);}return;}
        if (entry.directory() && entry.file() != null) { if(currentDirectory==null)selectedRoot=entry.file();browse(entry.file()); return; }
        if(entry.mime()!=null && entry.mime().startsWith("image/")){
            ArrayList<String> images=new ArrayList<>();int selected=-1;
            for(int k=Math.max(0,entries.indexOf(entry)-30);k<entries.size()&&images.size()<80;k++){
                MediaEntry image=entries.get(k);
                if(image.uri()==null||image.mime()==null||!image.mime().startsWith("image/")||image.uri().toString().length()>1500)continue;
                if(image==entry)selected=images.size();
                images.add(image.uri().toString());
            }
            if(selected<0){openUri(entry.uri(),entry.mime());return;}
            startActivity(new Intent(this,PlayerActivity.class).putExtra(PlayerActivity.EXTRA_URL,entry.uri().toString())
                .putExtra(PlayerActivity.EXTRA_MIME_TYPE,"image/*").putStringArrayListExtra("photos",images).putExtra("photo",selected));
            return;
        }
        java.util.ArrayList<String> urls=new java.util.ArrayList<>(), titles=new java.util.ArrayList<>(), captions=new java.util.ArrayList<>();
        int index=-1;
        int start=Math.max(0,entries.indexOf(entry)-24);
        for(int i=start;i<entries.size()&&urls.size()<60;i++){
            MediaEntry item=entries.get(i);
            if(item.directory()||item.uri()==null)continue;
            String type=item.mime()==null?guessMime(item.name()):item.mime();
            if(type==null || type.startsWith("image/") || item.uri().toString().length()>2048)continue;
            if(entry.mime()!=null && type.startsWith("audio/")!=entry.mime().startsWith("audio/"))continue;
            if(item==entry)index=urls.size();
            urls.add(item.uri().toString());
            Uri sidecar=subtitles.get(stem(item.name()));
            captions.add(sidecar==null||sidecar.toString().length()>1500?"":sidecar.toString());
            titles.add(item.name().substring(0,Math.min(160,item.name().length())));
        }
        if(index<0){openUri(entry.uri(),entry.mime());return;}
        startActivity(new Intent(this,PlayerActivity.class)
            .putExtra(PlayerActivity.EXTRA_URL,entry.uri().toString())
            .putExtra(PlayerActivity.EXTRA_TITLE,entry.name())
            .putExtra(PlayerActivity.EXTRA_MIME_TYPE,entry.mime())
            .putStringArrayListExtra("local_queue",urls).putStringArrayListExtra("local_titles",titles)
            .putStringArrayListExtra("sidecars",captions).putExtra("local_index",index));
    }

    private void openUri(Uri uri) {
        if(uri==null)return;
        try{openUri(uri,getContentResolver().getType(uri));}
        catch(SecurityException ex){Toast.makeText(this,R.string.no_media,Toast.LENGTH_SHORT).show();}
    }

    private void openUri(Uri uri, String mime) {
        if (uri == null) return;
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_URL, uri.toString());
        if (mime != null) intent.putExtra(PlayerActivity.EXTRA_MIME_TYPE, mime);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(intent);
    }

    @Override protected void onDestroy(){scanGeneration++;scanner.shutdownNow();super.onDestroy();}

    private boolean supported(String name, String mime) {
        if (mime != null && (mime.startsWith("video/") || mime.startsWith("audio/") || mime.startsWith("image/"))) return true;
        if (name == null) return false;
        return name.toLowerCase(Locale.ROOT).matches(".*\\.(mp4|mkv|webm|avi|mov|ts|m2ts|mp3|aac|m4a|m4b|flac|ogg|oga|opus|wav|amr|jpg|jpeg|png|webp|gif|bmp|heic|heif|avif)$");
    }

    private String guessMime(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.matches(".*\\.(jpg|jpeg|png|webp|gif|bmp|heic|heif|avif)$")) return "image/*";
        if (n.matches(".*\\.(mp3|aac|m4a|m4b|flac|ogg|oga|opus|wav|amr)$")) return "audio/*";
        return "video/*";
    }
}
