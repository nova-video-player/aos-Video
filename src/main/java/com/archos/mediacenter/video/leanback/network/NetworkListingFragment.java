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

package com.archos.mediacenter.video.leanback.network;

import com.archos.filecorelibrary.NetworkHost;

import android.net.Uri;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.archos.customizedleanback.widget.MyTitleView;
import com.archos.filecorelibrary.FileUtils;
import com.archos.filecorelibrary.ListingEngine;
import com.archos.filecorelibrary.MetaFile2;
import com.archos.filecorelibrary.samba.NetworkCredentialsDatabase;
import com.archos.mediacenter.filecoreextension.UriUtils;
import com.archos.mediacenter.utils.ShortcutDbAdapter;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.ShortcutDb;
import com.archos.mediacenter.video.leanback.filebrowsing.ListingFragment;
import com.archos.mediaprovider.NetworkScanner;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Created by vapillon on 17/04/15.
 */
public class NetworkListingFragment extends ListingFragment {

    private static final Logger log = LoggerFactory.getLogger(NetworkListingFragment.class);

    private long mShortcutId;
    private boolean mAnAncestorIsShortcut;
    private boolean mUserHasNoShortcutAtAll = true;

    private boolean isCurrentDirectoryIndexed = false;
    private boolean isHimselfIndexedFolder = false;
    private boolean isCurrentDirectoryShortcut = false;

    private boolean removeFromLibrary = false;
    protected boolean mCredentialsJustProvided = false;

    @Override
    protected  ListingFragment instantiateNewFragment() {
        return new NetworkListingFragment();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        checkIfIsShortcut();
        updateShortcutState();
        setupCredentialsOrb();
    }

    protected void setupCredentialsOrb() {
        if (mUri != null && "upnp".equals(mUri.getScheme())) {
            return;
        }
        if (getArguments() != null && getArguments().containsKey(ARG_CREDENTIALS_JUST_PROVIDED)) {
            mCredentialsJustProvided = getArguments().getBoolean(ARG_CREDENTIALS_JUST_PROVIDED, false);
        }
        // First orb is for credentials
        getTitleView().setOrb1IconResId(R.drawable.orb_cred);
        getTitleView().setOnOrb1ClickedListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                askForCredentials();
            }
        });
        setConnectionDescription();
    }

    @Override
    public void onCredentialRequired(Exception e) {
        if (log.isDebugEnabled()) log.debug("onCredentialRequired: ask for credentials");
        if (mCredentialsJustProvided) {
            log.warn("onCredentialRequired: credentials just provided but authentication failed, breaking loop");
            mCredentialsJustProvided = false;
            if (getActivity() != null) {
                Toast.makeText(getActivity(), R.string.error_credentials, Toast.LENGTH_SHORT).show();
            }
            onListingFatalError(e, ListingEngine.ErrorEnum.ERROR_AUTHENTICATION);
            return;
        }
        askForCredentials();
    }

    @Override
    public void onListingUpdate(List<? extends MetaFile2> files) {
        mCredentialsJustProvided = false;
        super.onListingUpdate(files);
    }

    protected void askForCredentials() {
        if (getParentFragmentManager().findFragmentByTag(NetworkServerCredentialsDialog.class.getCanonicalName()) == null) {
            NetworkServerCredentialsDialog dialog = new NetworkServerCredentialsDialog();
            Bundle args = new Bundle();
            if (mUri != null) {
                NetworkCredentialsDatabase.Credential cred = NetworkCredentialsDatabase.getInstance().getCredential(mUri.toString());
                if (cred != null) {
                    args.putString(NetworkServerCredentialsDialog.USERNAME, cred.getUsername());
                    args.putString(NetworkServerCredentialsDialog.PASSWORD, cred.getPassword());
                }
                args.putString(NetworkServerCredentialsDialog.PATH, mUri.getPath());
                args.putInt(NetworkServerCredentialsDialog.PORT, NetworkHost.port(mUri));
                args.putString(NetworkServerCredentialsDialog.REMOTE, NetworkHost.host(mUri));
                Integer type = UriUtils.getUriType(mUri);
                if (type != null && type != -1) {
                    args.putInt(NetworkServerCredentialsDialog.TYPE, type);
                }
                dialog.setArguments(args);
            }
            dialog.setOnConnectClickListener(new NetworkServerCredentialsDialog.onConnectClickListener() {
                @Override
                public void onConnectClick(String username, String path, String password, int port, int type, String remote, String domain) {
                    String scheme = UriUtils.getTypeUri(type);
                    if (path.isEmpty() || !path.startsWith("/")) {
                        path = "/" + path;
                    }
                    String uriToBuild = scheme + "://" + (!remote.isEmpty() ? NetworkHost.forUri(remote) + (port != -1 ? ":" + port : "") : "") + com.archos.filecorelibrary.FileUtils.escapeUriPathDelimiters(path);
                    mUri = Uri.parse(uriToBuild);
                    mCredentialsJustProvided = true;
                    setConnectionDescription();
                    startListing(mUri);
                }
            });
            dialog.setOnCancelClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    mCredentialsJustProvided = false;
                    onListingFatalError(null, ListingEngine.ErrorEnum.ERROR_AUTHENTICATION);
                }
            });
            dialog.show(getParentFragmentManager(), NetworkServerCredentialsDialog.class.getCanonicalName());
        }
    }

    protected void setConnectionDescription() {
        if (mUri != null) {
            String description = getString(R.string.network_guest);
            NetworkCredentialsDatabase.Credential cred = NetworkCredentialsDatabase.getInstance().getCredential(mUri.toString());
            if (cred != null) {
                String userName = cred.getUsername();
                if (userName != null && !userName.isEmpty()) {
                    description = userName;
                }
            }
            getTitleView().setOnOrb1Description(getString(R.string.network_connected_as, description));
        }
    }

    private final View.OnClickListener mOrbClickListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            if (isCurrentDirectoryShortcut) {
                deleteShortcut();
            } else {
                createShortcut();
                // asks if it is to be added immediately (i.e. index folder and not only add shortcut) if an ancestor is not indexed
                if (! mAnAncestorIsShortcut) askForIndexing();
            }
        }
    };

    protected void checkIfIsShortcut() {
        final String currentUri = mUri.toString();
        mUserHasNoShortcutAtAll = (ShortcutDb.STATIC.numberOfShortcuts(getActivity()) == 0) && (ShortcutDbAdapter.VIDEO.numberOfShortcuts(getActivity()) == 0);
        mShortcutId = ShortcutDb.STATIC.isShortcut(getActivity(), currentUri);
        mAnAncestorIsShortcut = ShortcutDbAdapter.VIDEO.isHimselfOrAncestorShortcut(getActivity(), currentUri);
        isHimselfIndexedFolder = ShortcutDbAdapter.VIDEO.isShortcut(getActivity(), currentUri) > 0;
        isCurrentDirectoryShortcut = (ShortcutDb.STATIC.isShortcut(getContext(), currentUri) != -1);
        if (log.isDebugEnabled()) log.debug("updateShortcutState: mUri={} -> mShortcutId={}, isCurrentDirectoryIndexed={}, mAnAncestorIsShortcut={}, isCurrentDirectoryShortcut={}", currentUri, mShortcutId, isCurrentDirectoryIndexed, mAnAncestorIsShortcut, isCurrentDirectoryShortcut);
    }

    /**
     * Check if the current folder is a shortcut or if one of his ancestor is.
     * Update the available actions (orbs) accordingly
     */
    protected void updateShortcutState() {
        checkIfIsShortcut();
        updateOrbIcon();
    }

    protected void updateOrbIcon() {
        if (!isAdded()) {
            log.warn("updateOrbIcon: Fragment not attached to a context");
            return;
        }

        removeFromLibrary = false;
        // if shortcut
        // -> if ancestor or himself indexed
        //   -> if indexed -> remove indexed (and remove shortcut in process)
        //   -> else remove shortcut (could be index but is handled in the NetworkShortcutDetailsFragment already)
        // -> else remove shortcut
        // else
        // -> if indexed -> remove indexed
        // -> else -> add shortcut (proposes to index as well)
        final MyTitleView titleView = getTitleView();
        titleView.hideHintMessage();
        titleView.setOnOrb3ClickedListener(mOrbClickListener);
        if (isCurrentDirectoryShortcut) {
            titleView.setOrb3IconResId(R.drawable.orb_minus);
            if (isCurrentDirectoryIndexed) {
                if (isHimselfIndexedFolder) {
                    titleView.setOnOrb3Description(getString(R.string.remove_from_indexed_folders));
                    removeFromLibrary = true;
                } else titleView.setOnOrb3Description(getString(R.string.remove_from_shortcuts));
            } else
                titleView.setOnOrb3Description(getString(R.string.remove_from_shortcuts));
        } else {
            if (isCurrentDirectoryIndexed) {
                titleView.setOrb3IconResId(R.drawable.orb_minus);
                titleView.setOnOrb3Description(getString(R.string.remove_from_indexed_folders));
                removeFromLibrary = true;
            } else {
                if (!canBeIndexed()) titleView.setOnOrb3ClickedListener(null); // set null listener to hide the orb
                else {
                    titleView.setOrb3IconResId(R.drawable.orb_plus);
                    titleView.setOnOrb3Description(getString(R.string.add_ssh_shortcut));
                }
                if (mUserHasNoShortcutAtAll)
                    titleView.setAndShowHintMessage(getString(R.string.help_overlay_network_shortcut_text1_lb));
            }
        }
    }

    /**
     * Returns true if this folder can be indexed
     * Is overridden by some child classes (UPnP)
     * @return
     */
    protected boolean canBeIndexed() {
        if (log.isDebugEnabled()) log.debug("canBeIndexed: mAnAncestorIsShortcut={}->{}", mAnAncestorIsShortcut, (!isEmpty() && !mAnAncestorIsShortcut));
        return (!isEmpty() && !mAnAncestorIsShortcut);
    }

    @Override
    public void onListingEnd() {
        super.onListingEnd();
        // Need to update the orb visibility once we know if the list is empty or not
        updateOrbIcon();
    }

    /** Add current Uri to the shortcut list */
    protected void createShortcut() {
        if (getActivity() == null) {
            log.error("createShortcut: null context, cannot create shortcut");
            return;
        }
        // only proposed for not a shortcut and not indexed folder (perhaps ancestor indexed but it will not propose to index)
        // thus only add STATIC shortcut and then propose to index in askForIndexing
        if (log.isDebugEnabled()) log.debug("createShortcut: ARG_TITLE={}, argument ARG_TITLE={}", ARG_TITLE, getArguments().getString(ARG_TITLE));
        String shortcutName = getArguments().getString(ARG_TITLE)!=null?getArguments().getString(ARG_TITLE):FileUtils.getName(mUri); //to avoid name like "33" in upnp
        if (log.isDebugEnabled()) log.debug("createShortcut: shorcutName={}, shortcutPath={}, lastPathSegment={}, friendlyUri={}", shortcutName, mUri.toString(), FileUtils.getName(mUri), getFriendlyUri());
        boolean result = ShortcutDb.STATIC.insertShortcut(getContext(), mUri, shortcutName, getFriendlyUri());
        if (result) {
            Toast.makeText(getActivity(), getString(R.string.shortcut_folder_added, shortcutName), Toast.LENGTH_SHORT).show();
            getActivity().setResult(NetworkRootFragment.RESULT_CODE_SHORTCUTS_MODIFIED);
        }
        else {
            Toast.makeText(getActivity(), R.string.error, Toast.LENGTH_SHORT).show();
        }
        updateShortcutState();
    }

    protected String getFriendlyUri() {
        if (log.isDebugEnabled()) log.debug("getFriendlyUri={}", mUri.toString());
        return mUri.toString();
    }

    protected String getTitleForAskForIndexing() {
        return FileUtils.getName(mUri);
    }

    protected String getShortcutName() {
        return FileUtils.getName(mUri);
    }

    protected Integer getMessageForAskForIndexing() {
        return R.string.add_all_items_to_library;
    }

    protected Integer getPositiveForAskForIndexing() {
        return R.string.add_to_indexed_folders;
    }

    protected Integer getNegativeForAskForIndexing() {
        return R.string.add_ssh_shortcut;
    }

    protected void askForIndexing() {
        new AlertDialog.Builder(getActivity())
                .setTitle(getTitleForAskForIndexing())
                .setMessage(getMessageForAskForIndexing())
                .setPositiveButton(getPositiveForAskForIndexing(), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialogInterface, int i) {
                        ShortcutDbAdapter.VIDEO.addShortcut(getActivity(),
                                new ShortcutDbAdapter.Shortcut(getShortcutName(), mUri.toString(), getFriendlyUri()));
                        ShortcutDb.STATIC.removeShortcut(getActivity(), mUri);
                        NetworkScanner.scanVideos(getActivity(), mUri);
                    }
                }).setNegativeButton(getNegativeForAskForIndexing(), null).show().getButton(DialogInterface.BUTTON_POSITIVE).requestFocus();
    }

    /** Remove current Uri from the shortcut list */
    protected void deleteShortcut() {
        String shortcutName = getArguments().getString(ARG_TITLE)!=null?getArguments().getString(ARG_TITLE):FileUtils.getName(mUri); //to avoid name like "33" in upnp
        boolean result = false;
        if (removeFromLibrary) result = ShortcutDbAdapter.VIDEO.deleteShortcut(getActivity(), mUri.toString());
        else result = ShortcutDb.STATIC.removeShortcut(getActivity(), mUri) > 0;
        if (result) {
            if (removeFromLibrary) {
                Toast.makeText(getActivity(), getString(R.string.indexed_folder_removed, shortcutName), Toast.LENGTH_SHORT).show();
                // Tell MediaScanner to remove the videos from this directory
                NetworkScanner.removeIndexedVideos(getActivity(), mUri);
                removeFromLibrary = false;
            } else {
                Toast.makeText(getActivity(), getString(R.string.shortcut_removed, shortcutName), Toast.LENGTH_SHORT).show();
            }
            getActivity().setResult(NetworkRootFragment.RESULT_CODE_SHORTCUTS_MODIFIED);
        }
        else {
            Toast.makeText(getActivity(), R.string.error, Toast.LENGTH_SHORT).show();
        }
        updateShortcutState();
    }
}
