package com.dot.gallery.cloud.di

import android.content.Context
import com.dot.gallery.cloud.core.MediaCapabilityProvider
import com.dot.gallery.cloud.core.ProviderInstanceFactory
import com.dot.gallery.cloud.core.ProviderType
import com.dot.gallery.cloud.dropbox.DropboxCloudProvider
import com.dot.gallery.cloud.google.GoogleDriveCloudProvider
import com.dot.gallery.cloud.google.GoogleOAuthHelper
import com.dot.gallery.cloud.google.GooglePhotosCloudProvider
import com.dot.gallery.cloud.mega.MegaCloudProvider
import com.dot.gallery.cloud.unified.CloudCredentialStore
import com.dot.gallery.core.injection.Singleton
import me.tatarka.inject.annotations.IntoSet
import me.tatarka.inject.annotations.Provides

/**
 * kotlin-inject multibinding contributions for Google Photos, Google Drive, Dropbox, and MEGA.
 */
interface UnifiedCloudProviderComponent {

    @Singleton
    @IntoSet
    @Provides
    fun provideGoogleDriveFactory(
        context: Context,
        oauthHelper: GoogleOAuthHelper,
        credentialStore: CloudCredentialStore
    ): ProviderInstanceFactory = object : ProviderInstanceFactory {
        override val providerType = ProviderType.GOOGLE_DRIVE
        override fun create(): MediaCapabilityProvider =
            GoogleDriveCloudProvider(context, oauthHelper, credentialStore)
    }

    @Singleton
    @IntoSet
    @Provides
    fun provideGooglePhotosFactory(
        context: Context,
        oauthHelper: GoogleOAuthHelper,
        credentialStore: CloudCredentialStore
    ): ProviderInstanceFactory = object : ProviderInstanceFactory {
        override val providerType = ProviderType.GOOGLE_PHOTOS
        override fun create(): MediaCapabilityProvider =
            GooglePhotosCloudProvider(context, oauthHelper, credentialStore)
    }

    @Singleton
    @IntoSet
    @Provides
    fun provideDropboxFactory(
        context: Context,
        credentialStore: CloudCredentialStore
    ): ProviderInstanceFactory = object : ProviderInstanceFactory {
        override val providerType = ProviderType.DROPBOX
        override fun create(): MediaCapabilityProvider =
            DropboxCloudProvider(context, credentialStore)
    }

    @Singleton
    @IntoSet
    @Provides
    fun provideMegaFactory(
        context: Context,
        credentialStore: CloudCredentialStore
    ): ProviderInstanceFactory = object : ProviderInstanceFactory {
        override val providerType = ProviderType.MEGA
        override fun create(): MediaCapabilityProvider =
            MegaCloudProvider(context, credentialStore)
    }

    @Singleton
    @IntoSet
    @Provides
    fun provideTele2DriveFactory(
        context: Context,
        credentialStore: CloudCredentialStore
    ): ProviderInstanceFactory = object : ProviderInstanceFactory {
        override val providerType = ProviderType.TELE2DRIVE
        override fun create(): MediaCapabilityProvider =
            com.dot.gallery.cloud.tele2drive.Tele2DriveCloudProvider(context, credentialStore)
    }
}
