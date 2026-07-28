package com.workbuddy.rokid2.recognition

class EquipmentRepository {

    private val devices: List<EquipmentEntry> = buildList {
        // === 服务器 (4台) ===
        add(
            EquipmentEntry(
                device = DeviceInfo(
                    assetId = "DC-SRV-000121",
                    name = "华为 RH2288V3 虚拟化服务器",
                    category = "server",
                    brand = "华为",
                    model = "RH2288V3",
                    serialNumber = "SN2103012345678",
                    room = "A1 机房",
                    rack = "A01-12U",
                    owner = "基础设施组",
                    status = "running",
                ),
                maintenance = MaintenanceInfo(
                    provider = "神州数码维保服务",
                    contractStatus = "active",
                    warrantyEndDate = "2027-06-30",
                    lastMaintenanceAt = "2026-06-15T09:30:00+08:00",
                    nextMaintenanceAt = "2026-09-15T09:30:00+08:00",
                    openIncidentCount = 1,
                    riskLevel = "medium",
                ),
            ),
        )
        add(
            EquipmentEntry(
                device = DeviceInfo(
                    assetId = "DC-SRV-000122",
                    name = "华为 RH2288V3 备份服务器",
                    category = "server",
                    brand = "华为",
                    model = "RH2288V3",
                    serialNumber = "SN2103012345679",
                    room = "A1 机房",
                    rack = "A02-08U",
                    owner = "基础设施组",
                    status = "running",
                ),
                maintenance = MaintenanceInfo(
                    provider = "神州数码维保服务",
                    contractStatus = "active",
                    warrantyEndDate = "2027-06-30",
                    lastMaintenanceAt = "2026-06-10T14:00:00+08:00",
                    nextMaintenanceAt = "2026-09-10T14:00:00+08:00",
                    openIncidentCount = 0,
                    riskLevel = "low",
                ),
            ),
        )
        add(
            EquipmentEntry(
                device = DeviceInfo(
                    assetId = "DC-SRV-000123",
                    name = "浪潮 NF5280M6 数据库服务器",
                    category = "server",
                    brand = "浪潮",
                    model = "NF5280M6",
                    serialNumber = "SN2205018765432",
                    room = "B2 机房",
                    rack = "B05-20U",
                    owner = "数据库组",
                    status = "running",
                ),
                maintenance = MaintenanceInfo(
                    provider = "浪潮原厂维保",
                    contractStatus = "expiring",
                    warrantyEndDate = "2026-12-31",
                    lastMaintenanceAt = "2026-04-20T10:00:00+08:00",
                    nextMaintenanceAt = "2026-10-20T10:00:00+08:00",
                    openIncidentCount = 2,
                    riskLevel = "high",
                ),
            ),
        )
        add(
            EquipmentEntry(
                device = DeviceInfo(
                    assetId = "DC-SRV-000124",
                    name = "Dell PowerEdge R750 应用服务器",
                    category = "server",
                    brand = "Dell",
                    model = "PowerEdge R750",
                    serialNumber = "DELL2207ABC8901",
                    room = "B2 机房",
                    rack = "B06-15U",
                    owner = "应用组",
                    status = "maintenance",
                ),
                maintenance = MaintenanceInfo(
                    provider = "戴尔原厂维保",
                    contractStatus = "expired",
                    warrantyEndDate = "2026-03-15",
                    lastMaintenanceAt = "2025-12-01T09:00:00+08:00",
                    nextMaintenanceAt = "已逾期",
                    openIncidentCount = 3,
                    riskLevel = "high",
                ),
            ),
        )

        // === 交换机 (3台) ===
        add(
            EquipmentEntry(
                device = DeviceInfo(
                    assetId = "DC-SW-000221",
                    name = "华为 CE6881 数据中心交换机",
                    category = "switch",
                    brand = "华为",
                    model = "CE6881-48S6CQ-EI",
                    serialNumber = "HWCE20230102001",
                    room = "A1 机房",
                    rack = "A10-42U",
                    owner = "网络组",
                    status = "running",
                ),
                maintenance = MaintenanceInfo(
                    provider = "华为原厂维保",
                    contractStatus = "active",
                    warrantyEndDate = "2028-01-15",
                    lastMaintenanceAt = "2026-05-10T08:00:00+08:00",
                    nextMaintenanceAt = "2026-08-10T08:00:00+08:00",
                    openIncidentCount = 0,
                    riskLevel = "low",
                ),
            ),
        )
        add(
            EquipmentEntry(
                device = DeviceInfo(
                    assetId = "DC-SW-000222",
                    name = "华为 CE6881 汇聚交换机",
                    category = "switch",
                    brand = "华为",
                    model = "CE6881-48S6CQ-EI",
                    serialNumber = "HWCE20230102003",
                    room = "A1 机房",
                    rack = "A11-42U",
                    owner = "网络组",
                    status = "running",
                ),
                maintenance = MaintenanceInfo(
                    provider = "华为原厂维保",
                    contractStatus = "active",
                    warrantyEndDate = "2028-01-15",
                    lastMaintenanceAt = "2026-05-12T08:00:00+08:00",
                    nextMaintenanceAt = "2026-08-12T08:00:00+08:00",
                    openIncidentCount = 0,
                    riskLevel = "low",
                ),
            ),
        )
        add(
            EquipmentEntry(
                device = DeviceInfo(
                    assetId = "DC-SW-000223",
                    name = "Cisco Nexus 93180YC-FX 核心交换机",
                    category = "switch",
                    brand = "Cisco",
                    model = "Nexus 93180YC-FX",
                    serialNumber = "CSCO2022NX931801",
                    room = "B2 机房",
                    rack = "B01-40U",
                    owner = "网络组",
                    status = "running",
                ),
                maintenance = MaintenanceInfo(
                    provider = "思科金牌代理维保",
                    contractStatus = "active",
                    warrantyEndDate = "2027-09-30",
                    lastMaintenanceAt = "2026-03-01T09:00:00+08:00",
                    nextMaintenanceAt = "2026-09-01T09:00:00+08:00",
                    openIncidentCount = 1,
                    riskLevel = "medium",
                ),
            ),
        )

        // === UPS (3台) ===
        add(
            EquipmentEntry(
                device = DeviceInfo(
                    assetId = "DC-UPS-000321",
                    name = "华为 UPS5000-E 不间断电源",
                    category = "ups",
                    brand = "华为",
                    model = "UPS5000-E-200K",
                    serialNumber = "HWUPS20210101001",
                    room = "A1 机房",
                    rack = "A00-UPS区",
                    owner = "动力组",
                    status = "running",
                ),
                maintenance = MaintenanceInfo(
                    provider = "华为原厂维保",
                    contractStatus = "active",
                    warrantyEndDate = "2027-12-31",
                    lastMaintenanceAt = "2026-07-01T09:00:00+08:00",
                    nextMaintenanceAt = "2026-10-01T09:00:00+08:00",
                    openIncidentCount = 0,
                    riskLevel = "low",
                ),
            ),
        )
        add(
            EquipmentEntry(
                device = DeviceInfo(
                    assetId = "DC-UPS-000322",
                    name = "施耐德 Galaxy VX 模块化UPS",
                    category = "ups",
                    brand = "施耐德",
                    model = "Galaxy VX 500kW",
                    serialNumber = "SCH2022031500001",
                    room = "B2 机房",
                    rack = "B00-UPS区",
                    owner = "动力组",
                    status = "running",
                ),
                maintenance = MaintenanceInfo(
                    provider = "施耐德原厂维保",
                    contractStatus = "active",
                    warrantyEndDate = "2028-03-14",
                    lastMaintenanceAt = "2026-06-01T09:00:00+08:00",
                    nextMaintenanceAt = "2026-12-01T09:00:00+08:00",
                    openIncidentCount = 0,
                    riskLevel = "low",
                ),
            ),
        )
        add(
            EquipmentEntry(
                device = DeviceInfo(
                    assetId = "DC-UPS-000323",
                    name = "山特 3C3 Pro 蓄电池组",
                    category = "ups",
                    brand = "山特",
                    model = "3C3 Pro 200kVA",
                    serialNumber = "ST2021093000008",
                    room = "A1 机房",
                    rack = "A00-电池间",
                    owner = "动力组",
                    status = "warning",
                ),
                maintenance = MaintenanceInfo(
                    provider = "第三方维保服务",
                    contractStatus = "expiring",
                    warrantyEndDate = "2026-09-30",
                    lastMaintenanceAt = "2026-01-15T09:00:00+08:00",
                    nextMaintenanceAt = "2026-07-15T09:00:00+08:00",
                    openIncidentCount = 1,
                    riskLevel = "medium",
                ),
            ),
        )
    }

    fun lookup(barcodeValue: String): EquipmentEntry? {
        val cleaned = barcodeValue.trim()
        return devices.firstOrNull { entry ->
            entry.device.assetId.equals(cleaned, ignoreCase = true) ||
                entry.device.serialNumber.equals(cleaned, ignoreCase = true)
        }
    }

    fun lookupByOcr(text: String): EquipmentEntry? {
        val cleaned = text.trim()
        return devices.firstOrNull { entry ->
            entry.device.serialNumber.equals(cleaned, ignoreCase = true) ||
                entry.device.model.equals(cleaned, ignoreCase = true)
        }
    }

    fun allDevices(): List<EquipmentEntry> = devices.toList()
}

data class EquipmentEntry(
    val device: DeviceInfo,
    val maintenance: MaintenanceInfo,
)
