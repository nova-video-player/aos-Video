// Copyright 2017 Archos SA
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.archos.mediacenter.video.browser.filebrowsing.network;

import com.archos.filecorelibrary.NetworkHost;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import android.view.ContextMenu;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.os.BundleCompat;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.archos.filecorelibrary.FileUtils;
import com.archos.mediacenter.utils.ActionItem;
import com.archos.mediacenter.utils.QuickAction;
import com.archos.mediacenter.utils.ShortcutDbAdapter;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.BrowserCategory;
import com.archos.mediacenter.video.browser.ShortcutDb;
import com.archos.mediacenter.video.browser.filebrowsing.network.FtpBrowser.BrowserBySFTP;
import com.archos.mediacenter.video.browser.filebrowsing.network.SmbBrowser.BrowserBySmb;
import com.archos.mediacenter.video.browser.filebrowsing.network.UpnpBrowser.BrowserByUpnp;
import com.archos.mediaprovider.NetworkScanner;
import com.archos.mediaprovider.video.NetworkScannerServiceVideo;
import com.archos.mediaprovider.video.LoaderUtils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public abstract class NewRootFragment extends Fragment implements WorkgroupShortcutAndServerAdapter.OnShortcutTapListener,  WorkgroupShortcutAndServerAdapter.OnRefreshClickListener, NetworkScannerServiceVideo.ScannerListener {

    private static final Logger log = LoggerFactory.getLogger(NewRootFragment.class);

    private RecyclerView mDiscoveryList;
    private RecyclerView.LayoutManager mLayoutManager;
    protected RootFragmentAdapter mAdapter;
    private Toast mToast;
    protected QuickAction mQuickAction;
    private ShortcutDbAdapter.Shortcut mSelectedShortcut;

    @Override
    public void onShortcutTap(Uri uri) {
        // Build root Uri from shortcut Uri
        String rootUriString = uri.getScheme() + "://" + NetworkHost.uriHost(uri);
        if (NetworkHost.port(uri) != -1) {
            rootUriString += ":" + NetworkHost.port(uri);
        }
        rootUriString += "/";// important to end with "/"
        Uri rootUri = Uri.parse(rootUriString);
        String lastPathSegment = FileUtils.getName(uri);
        Bundle args = new Bundle();
        args.putParcelable(BrowserByNetwork.CURRENT_DIRECTORY, uri);
        args.putString(BrowserByNetwork.TITLE
                , lastPathSegment);
        args.putString(BrowserByNetwork.SHARE_NAME, lastPathSegment);

        Fragment f;
        if ("smb".equals(uri.getScheme())) {
            f = new BrowserBySmb();
            f.setArguments(args);
        } else if ("upnp".equals(uri.getScheme())) {
            f = new BrowserByUpnp();
            f.setArguments(args);
        } else {
            f = new BrowserBySFTP();
            f.setArguments(args);
        }
        BrowserCategory category = (BrowserCategory) getActivity().getSupportFragmentManager().findFragmentById(R.id.category);
        category.startContent(f);
    }

    @Override
    public void onUnavailableShortcutTap(Uri uri) {
        if (mToast != null) {
            mToast.cancel(); // if we don't do that we have a very long toast in case user press on several shortcuts in row
        }
        mToast = Toast.makeText(getActivity(), getString(R.string.server_not_available_2, uri.getHost()), Toast.LENGTH_SHORT);
        mToast.show();
    }

    @Override
    public void onRefreshClickListener(View v, final Uri uri) {
        // Network shortcut

        mQuickAction = new QuickAction(v);

        ActionItem rescanAction = new ActionItem();
        rescanAction.setTitle(getString(R.string.network_reindex));
        rescanAction.setIcon(ContextCompat.getDrawable(getActivity(), R.drawable.ic_menu_refresh));
        rescanAction.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                // Rescan the contents of the folder
                NetworkScanner.scanVideos(getActivity(), uri);
                if (log.isDebugEnabled()) log.debug("onRefreshClickListener: scanVideos {}", uri);
                if(ShortcutDbAdapter.VIDEO.isShortcut(getActivity(), uri.toString())<0){
                    //if not a shortcut = indexed folder, add as indexed folder and remove static shortcut
                    if(ShortcutDb.STATIC.isShortcut(getContext(), uri.toString()) != -1)
                        ShortcutDb.STATIC.removeShortcut(getActivity(), uri);
                    ShortcutDbAdapter.VIDEO.addShortcut(getActivity(), new ShortcutDbAdapter.Shortcut(FileUtils.getName(uri), uri.toString()));
                    loadIndexedShortcuts();
                }
                // Close the popup
                mQuickAction.dismiss();
            }
        });
        mQuickAction.addActionItem(rescanAction);
        mQuickAction.setAnimStyle(QuickAction.ANIM_REFLECT);
        mQuickAction.show();
        final View fv = v;
        mQuickAction.setOnDismissListener(new PopupWindow.OnDismissListener() {
            public void onDismiss() {
                fv.invalidate();
                mQuickAction.onClose();
            }
        });
    }

    public NewRootFragment() {
        if (log.isDebugEnabled()) log.debug("SambaDiscoveryFragment() constructor {}", this);
    }
    @Override
    public void onAttach(Context context){
        super.onAttach(context);
        // Adapter need to be instantiate ASAP because setOnShareOpenListener() may be called before onCreateView()
        mAdapter = getAdapter();
        mAdapter.setOnRefreshClickListener(this);
        mAdapter.setOnCreateContextMenuListener(this);
        mAdapter.setOnShortcutTapListener(this);

        //refresh when scan state changes to show or hide "refresh indexing" arrow
        NetworkScannerServiceVideo.addListener(this);
    }

    @SuppressLint("NotifyDataSetChanged")
    @Override
    public void onScannerStateChanged() {
        mAdapter.notifyDataSetChanged();
    }

    protected abstract RootFragmentAdapter getAdapter();

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(Menu menu, MenuInflater menuInflater) {
                menu.add(0, R.string.rescan_indexed_folders, Menu.NONE, R.string.rescan_indexed_folders).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
                menu.add(0, R.string.manually_create_share, Menu.NONE, R.string.manually_create_share).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
                onContributeMenu(menu);
            }
            @SuppressWarnings("deprecation") // setRetainInstance: keeps dialog listener instance until ViewModel refactor
            @Override
            public boolean onMenuItemSelected(MenuItem item) {
                if (item.getItemId() == R.string.rescan_indexed_folders) {
                    rescanAvailableShortcuts();
                    return true;
                } else if (item.getItemId() == R.string.manually_create_share) {
                    CreateShareDialog shareDialog = new CreateShareDialog();
                    shareDialog.setRetainInstance(true);
                    shareDialog.show(getParentFragmentManager(), "CreateShareDialog");
                    shareDialog.setOnShortcutCreatedListener(new CreateShareDialog.OnShortcutCreatedListener() {
                        @Override
                        public void onShortcutCreated(String path) {
                            loadIndexedShortcuts();
                        }
                    });
                    return true;
                }
                return onHandleMenuItem(item);
            }
        }, getViewLifecycleOwner());
    }

    protected void onContributeMenu(Menu menu) {}
    protected boolean onHandleMenuItem(MenuItem item) { return false; }
    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
        super.onCreateContextMenu(menu, v, menuInfo);
        menu.add(0, R.string.remove_from_indexed_folders, 0, R.string.remove_from_indexed_folders);
        menu.add(0, R.string.open_indexed_folder, 0, R.string.open_indexed_folder);
        menu.add(0, R.string.network_reindex, 0, R.string.network_reindex);
        mSelectedShortcut = ((WorkgroupShortcutAndServerAdapter.ShortcutViewHolder) v.getTag()).getShortcut();
    }
    protected abstract void rescanAvailableShortcuts();
    @Override
    public boolean onContextItemSelected(MenuItem item) {
        int itemId = item.getItemId();

        if (itemId == R.string.remove_from_indexed_folders) {
            if (LoaderUtils.getScrapeInProgress()) {
                LoaderUtils.setScrapeInProgress(false);
            }
            removeShortcut(mSelectedShortcut);
            return true;
        } else if (itemId == R.string.open_indexed_folder) {
            onShortcutTap(Uri.parse(mSelectedShortcut.getUri()));
            return true;
        } else if (itemId == R.string.network_reindex) {
            NetworkScanner.scanVideos(getActivity(), Uri.parse(mSelectedShortcut.getUri()));
            return true;
        }

        return super.onContextItemSelected(item);
    }
    private void removeShortcut(ShortcutDbAdapter.Shortcut shortcut) {
        // Remove the shortcut from the list
        ShortcutDbAdapter.VIDEO.deleteShortcut(getActivity(),shortcut.getUri().toString());
        loadIndexedShortcuts();
        String text = getString(R.string.indexed_folder_removed, shortcut.getName());
        Toast.makeText(getActivity(), text, Toast.LENGTH_SHORT).show();
        // Send a delete request to MediaScanner
        NetworkScanner.removeIndexedVideos(getActivity(), shortcut.getUri());

        // Update the menu items
        getActivity().invalidateOptionsMenu();
    }
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (log.isDebugEnabled()) log.debug("onCreate");
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (log.isDebugEnabled()) log.debug("onDestroy");
    }

    @Override
    public void onDetach() {
        super.onDetach();
        if (log.isDebugEnabled()) log.debug("onDetach");
        NetworkScannerServiceVideo.removeListener(this);

    }
    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if(mLayoutManager!=null)
            outState.putParcelable("mLayoutManager", mLayoutManager.onSaveInstanceState()); // Save the layout manager state (that's cool we don't even know what it is doing inside!)
        mAdapter.onSaveInstanceState(outState);        // Save the adapter "saved instance" parameters
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        if (log.isDebugEnabled()) log.debug("onCreateView");
        View v = inflater.inflate(R.layout.samba_discovery_fragment, container, false);

        mDiscoveryList = (RecyclerView)v.findViewById(R.id.discovery_list);
        mLayoutManager = new LinearLayoutManager(getActivity());
        mDiscoveryList.setLayoutManager(mLayoutManager);
        mDiscoveryList.setHasFixedSize(false); // there are separators
        mDiscoveryList.setAdapter(mAdapter);
        mDiscoveryList.setFocusable(false);
        if (savedInstanceState!=null) {
            mAdapter.onRestoreInstanceState(savedInstanceState); // Restore the adapter "saved instance" parameters
            mLayoutManager.onRestoreInstanceState(BundleCompat.getParcelable(savedInstanceState, "mLayoutManager", Parcelable.class)); // Restore the layout manager state
        }

        loadIndexedShortcuts();
        return v;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (log.isDebugEnabled()) log.debug("onDestroyView");
    }

    @Override
    public void onResume() {
        super.onResume();
        if (log.isDebugEnabled()) log.debug("onResume");
        loadIndexedShortcuts();
    }

    protected abstract void loadIndexedShortcuts();

    @Override
    public void onPause() {
        super.onPause();
        if (log.isDebugEnabled()) log.debug("onPause");
    }

}
