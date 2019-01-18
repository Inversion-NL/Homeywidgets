package inversion.nl.homeywidgets.Containers;

public class HomeyInfo {

    private int Id;
    private String cloudId;
    private String ipAddress;
    private String token;

    public HomeyInfo(int id, String cloudId, String token, String ipAddress) {
        Id = id;
        this.cloudId = cloudId;
        this.ipAddress = ipAddress;
    }

    public int getId() {
        return Id;
    }

    public void setId(int id) {
        Id = id;
    }

    public String getCloudId() {
        return cloudId;
    }

    public void setCloudId(String cloudId) {
        this.cloudId = cloudId;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    @Override
    public String toString() {
        return "HomeyInfo{" +
                "Id=" + Id +
                ", cloudId='" + cloudId + '\'' +
                ", ipAddress='" + ipAddress + '\'' +
                '}';
    }
}