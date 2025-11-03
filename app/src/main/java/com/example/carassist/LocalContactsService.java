package com.example.carassist;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class LocalContactsService {
    private static final String TAG = "LocalContactsService";
    private final Context context;
    private final ContentResolver contentResolver;

    public LocalContactsService(Context context) {
        this.context = context;
        this.contentResolver = context.getContentResolver();
    }

    /**
     * Find email address by contact name (fuzzy matching)
     */
    public String findEmailAddress(String contactName) {
        Log.d(TAG, "Searching for contact: " + contactName);

        try {
            List<Contact> matches = findContactMatches(contactName);

            if (matches.isEmpty()) {
                Log.d(TAG, "No contacts found for: " + contactName);
                return null;
            }

            // Return the first match's primary email
            Contact firstMatch = matches.get(0);
            Log.d(TAG, "Found contact: " + firstMatch.displayName + " -> " + firstMatch.email);
            return firstMatch.email;

        } catch (SecurityException e) {
            Log.e(TAG, "Contacts permission denied", e);
            return null;
        } catch (Exception e) {
            Log.e(TAG, "Error searching contacts", e);
            return null;
        }
    }

    /**
     * Get multiple contact matches for ambiguous names
     */
    public List<Contact> findContactMatches(String partialName) {
        List<Contact> contacts = new ArrayList<>();

        if (partialName == null || partialName.trim().isEmpty()) {
            return contacts;
        }

        String searchName = partialName.trim().toLowerCase(Locale.US);

        Cursor cursor = null;
        try {
            // Query contacts with email addresses
            String selection = ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY + " LIKE ?";
            String[] selectionArgs = new String[]{"%" + searchName + "%"};

            String[] projection = {
                    ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY,
                    ContactsContract.CommonDataKinds.Email.ADDRESS,
                    ContactsContract.CommonDataKinds.Email.TYPE
            };

            String sortOrder = ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY + " ASC";

            cursor = contentResolver.query(
                    ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder
            );

            if (cursor != null && cursor.moveToFirst()) {
                do {
                    String displayName = cursor.getString(cursor.getColumnIndexOrThrow(
                            ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY));
                    String email = cursor.getString(cursor.getColumnIndexOrThrow(
                            ContactsContract.CommonDataKinds.Email.ADDRESS));
                    int emailType = cursor.getInt(cursor.getColumnIndexOrThrow(
                            ContactsContract.CommonDataKinds.Email.TYPE));

                    if (email != null && !email.isEmpty()) {
                        contacts.add(new Contact(displayName, email, getEmailTypeString(emailType)));
                    }

                } while (cursor.moveToNext() && contacts.size() < 10); // Limit results
            }

            Log.d(TAG, "Found " + contacts.size() + " contact matches for: " + searchName);

        } catch (Exception e) {
            Log.e(TAG, "Error querying contacts", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }

        return contacts;
    }

    /**
     * Get all contact matches for user selection
     */
    public List<String> getContactDisplayNames(String partialName) {
        List<String> displayNames = new ArrayList<>();
        List<Contact> contacts = findContactMatches(partialName);

        for (Contact contact : contacts) {
            displayNames.add(contact.displayName);
        }

        return displayNames;
    }

    private String getEmailTypeString(int emailType) {
        switch (emailType) {
            case ContactsContract.CommonDataKinds.Email.TYPE_HOME:
                return "Home";
            case ContactsContract.CommonDataKinds.Email.TYPE_WORK:
                return "Work";
            case ContactsContract.CommonDataKinds.Email.TYPE_MOBILE:
                return "Mobile";
            case ContactsContract.CommonDataKinds.Email.TYPE_OTHER:
                return "Other";
            default:
                return "Unknown";
        }
    }

    /**
     * Contact data model
     */
    public static class Contact {
        public String displayName;
        public String email;
        public String emailType;

        public Contact(String displayName, String email, String emailType) {
            this.displayName = displayName;
            this.email = email;
            this.emailType = emailType;
        }

        @Override
        public String toString() {
            return displayName + " (" + email + ")";
        }
    }
}