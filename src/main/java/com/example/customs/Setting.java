package com.example.customs;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "settings")
public class Setting {

    @Id
    @Column(name = "config_key")
    private String keyName;

    @Column(name = "config_value", length = 4000)
    private String value;

    public Setting() {}

    public Setting(String keyName, String value) {
        this.keyName = keyName;
        this.value = value;
    }

    public String getKey() { return keyName; }
    public void setKey(String keyName) { this.keyName = keyName; }
    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }
}